/* Pantalla de cortes al estilo InShot: cursor fijo y la tira se desliza. Vista previa en lienzo; los segmentos pueden venir de varios videos. */
import { h, mount } from '../../../shared/dom.js';
import { boundAt } from '../timing/frames.js';
import * as C from '../project/clips.js';
import { locate, startOf, lengthOf, speedOf } from '../timing/timeline.js';
import * as H from '../project/history.js';
import { createPlayer } from '../preview/player.js';
import { renderClips } from '../export/render.js';
import * as P from '../project/project.js';
import { openSource, loadThumbs } from '../media/source.js';

const ICONS = {
  cut: 'M6 9a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 21a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM8 8l12 10M8 16L20 6',
  turn: 'M20 11a8 8 0 1 0-2 6M20 4v7h-7',
  flip: 'M12 3v18M9 7l-6 10h6zM15 7l6 10h-6z',
  add: 'M12 5v14M5 12h14',
  sound: 'M4 9h4l5-4v14l-5-4H4zM17 9l4 6M21 9l-4 6',
  split: 'M12 3v18M8 7H4v10h4M16 7h4v10h-4',
  trash: 'M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13',
  left: 'M20 12H5M11 6l-6 6 6 6',
  right: 'M4 12h15M13 6l6 6-6 6',
};
/* se abre suelto, fuera del diálogo: el «cancel» del selector sube por el árbol y cerraría el editor */
const pickVideos = () => new Promise(ok => {
  const input = h('input', { type: 'file', accept: 'video/*', multiple: true });
  input.onchange = () => ok([...input.files]);
  input.oncancel = () => ok([]);
  input.click();
});

async function run(files) {
  const first = files[0];
  const video = h('canvas', { class: 'ed-view' });
  const sources = new Map(), ending = new AbortController();
  let player, playing = false;
  const time = h('span', { class: 'ed-time' }, 'Leyendo…');
  const track = h('div', { class: 'ed-track' }), strip = h('div', { class: 'ed-strip' }, track);
  const result = h('div', { class: 'ed-result' });
  const dialog = h('dialog', { class: 'ed', 'aria-label': 'Editar video' });
  let close;
  const button = (text, fn, label) => h('button', { type: 'button', onclick: fn, 'aria-label': label || text }, text);
  const tool = (name, text, fn) => {
    const b = button('', fn, text);
    b.innerHTML = `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${ICONS[name]}"/></svg><span>${text}</span>`;
    return b;
  };
  const open = () => {
    dialog.showModal();
    close = window.Visor.router.openLayer(() => {
      ending.abort(); player?.close(); sources.forEach(s => s.close());
      window.Visor.awake('editor', false); dialog.close(); dialog.remove();
    });
  };
  dialog.addEventListener('cancel', e => { e.preventDefault(); if (e.target === dialog) close(); });
  document.body.append(dialog);
  const head = h('header', {}, button('‹', () => close(), 'Volver'));
  dialog.append(head, video, time, result);
  open();

  /* abre un archivo como fuente nueva, o devuelve la que ya tiene; null = no se puede editar */
  const addSource = async (file, id = P.newSourceId(sources.keys())) => {
    const known = [...sources.values()].find(s => P.findFile(P.refOf(s.id, s.file), [file]));
    if (known) return known;
    try {
      const source = await openSource(id, file);
      if (ending.signal.aborted) { source.close(); return null; }
      sources.set(id, source);
      return source;
    } catch (e) { console.error(e); return null; }
  };
  const fullClip = s => C.fullClip(s.id, s.bounds);

  /* lo guardado puede usar otros videos: se buscan entre lo elegido y «Mis archivos» y, si faltan, se piden */
  const key = `ed1|${first.name}|${first.size}|${first.lastModified}`;
  let saved;
  try { saved = P.load(JSON.parse(localStorage.getItem(key)), first); } catch {}
  let available = [...files, ...window.Visor.workspace.entries.map(e => e.file)];
  while (saved) {
    const missing = [];
    for (const ref of saved.sources) {
      if (sources.has(ref.id)) continue;
      const file = P.findFile(ref, available);
      if (!file || (await addSource(file, ref.id))?.id !== ref.id) missing.push(ref);
    }
    if (!missing.length || ending.signal.aborted) break;
    time.textContent = 'Este montaje también usa: ' + missing.map(r => r.name).join(', ');
    const more = await new Promise(ok => mount(result,
      button('Elegir esos videos', () => pickVideos().then(ok)),
      button('Quitarlos del montaje', () => ok(null))));
    mount(result); time.textContent = 'Leyendo…';
    if (more) available = [...more, ...available];
    else {
      saved = P.without(saved, missing.map(r => r.id));
    }
  }
  if (saved && !saved.clips.every(c => c.out <= sources.get(c.input).end + 0.001)) saved = null;

  /* lo elegido que el montaje no traía se añade al final */
  let list = saved?.clips || [];
  const failed = [];
  for (const file of saved && files.length === 1 ? [] : files) {
    if (ending.signal.aborted) return;
    const source = await addSource(file);
    if (!source) failed.push(file.name);
    else if (!list.some(c => c.input === source.id)) list = C.add(list, fullClip(source));
  }
  if (ending.signal.aborted) return;
  if (!list.length) { time.textContent = 'No se puede editar este video. Prueba a convertirlo a MP4.'; return; }
  if (failed.length) result.textContent = 'No se pudo abrir: ' + failed.join(', ');
  player = createPlayer(video, sources);

  let history = H.start({ format: saved?.format || P.FORMAT, clips: list });
  let pos = 0, selected = null, pps = 60, scrolled = 0, dragging = false;
  const sourceOf = c => sources.get(c.input), boundsFor = c => sourceOf(c).bounds;
  let strips = Promise.resolve();
  const clips = () => history.now.clips;
  const format = () => history.now.format;
  const total = () => startOf(clips(), clips().length);
  const here = () => locate(clips(), pos, boundsFor);
  const current = () => clips().find(c => c.id === selected) || clips()[here().i];
  const fmt = t => `${Math.floor(t / 60)}:${(t % 60).toFixed(2).padStart(5, '0')}`;

  function show(seek = true) {
    const { i, frame } = here(), bounds = boundsFor(clips()[i]);
    time.textContent = `${fmt(pos)} / ${fmt(total())}  cuadro ${frame + 1}` + (sources.size > 1 ? ` · ${sourceOf(clips()[i]).file.name}` : '');
    if (seek) player.seek((bounds[frame] + bounds[frame + 1]) / 2, history.now, i);
    return i;
  }
  function place() { strip.scrollLeft = pos * pps; scrolled = strip.scrollLeft; }
  function go(t) { pos = Math.min(total(), Math.max(0, t)); place(); show(); }
  function draw(list = clips()) {
    track.replaceChildren(...list.map(c => {
      const block = h('div', { class: 'ed-block' + (c.id === selected ? ' on' : '') + (c.mute ? ' mute' : ''),
        onclick: () => { selected = selected === c.id ? null : c.id; draw(); } });
      block.style.width = lengthOf(c) * pps + 'px';
      const { thumbs, step } = sourceOf(c);
      for (let k = Math.floor(c.in / step); k * step < c.out; k++) {
        if (!thumbs[k]) continue;   // sin imagen todavía no se crea el <img>: evita el icono roto
        const img = h('img', { src: thumbs[k], alt: '', draggable: false });
        img.style.left = (k * step - c.in) / speedOf(c) * pps + 'px';
        img.style.width = step / speedOf(c) * pps + 'px';
        block.append(img);
      }
      if (c.id === selected) for (const edge of ['in', 'out'])
        block.append(h('i', { class: 'ed-grip ' + edge, onpointerdown: e => drag(e, c.id, edge), onclick: e => e.stopPropagation() }));
      return block;
    }));
  }
  const keep = () => {
    const refs = [...sources.values()].map(s => P.refOf(s.id, s.file));
    try { localStorage.setItem(key, JSON.stringify(P.save(history.now, refs))); } catch {}
  };
  /* focus: segmento que el cursor debe seguir; sin él, el cursor no cambia de instante */
  function apply(next, focus) {
    pause();
    const { i } = here(), old = clips()[i], offset = old.id === focus ? pos - startOf(clips(), i) : 0;
    history = next;
    keep();
    const j = clips().findIndex(c => c.id === focus);
    if (j >= 0) pos = startOf(clips(), j) + Math.min(offset, lengthOf(clips()[j]) - 1e-3);
    if (!clips().some(c => c.id === selected)) selected = null;
    draw(); go(pos);
  }
  const commit = (list, focus) => apply(H.commit(history, list === clips() ? history.now : { ...history.now, clips: list }), focus);
  /* arrastrar un borde del bloque elegido; se confirma al soltar */
  function drag(e, id, edge) {
    e.preventDefault(); e.stopPropagation(); pause();
    const before = clips(), c = before.find(x => x.id === id), bounds = boundsFor(c), x0 = e.clientX, first = boundAt(bounds, c[edge]), i0 = before.indexOf(c);
    let next = before;
    dragging = true;
    const moving = ev => {
      const n = boundAt(bounds, c[edge] + (ev.clientX - x0) / pps * speedOf(c)) - first;
      next = C.nudge(before, id, edge, n, bounds);
      const now = next.find(x => x.id === id);
      draw(next);
      if (edge === 'in') track.style.marginLeft = (now.in - c.in) / speedOf(c) * pps + 'px';
      const f = boundAt(bounds, now[edge]) - (edge === 'out' ? 1 : 0);
      player.seek((bounds[f] + bounds[f + 1]) / 2, { ...history.now, clips: next }, i0);
      time.textContent = `Dura ${fmt(lengthOf(now))}  cuadro ${f + 1}`;
    };
    const stop = () => {
      removeEventListener('pointermove', moving); removeEventListener('pointerup', stop); removeEventListener('pointercancel', stop);
      dragging = false; track.style.marginLeft = '';
      const i = next.findIndex(x => x.id === id), now = next[i];
      const t = startOf(next, i) + (edge === 'out' ? (bounds[boundAt(bounds, now.out) - 1] - now.in) / speedOf(now) : 0);
      pos = t; commit(next);
    };
    addEventListener('pointermove', moving); addEventListener('pointerup', stop); addEventListener('pointercancel', stop);
  }
  strip.addEventListener('scroll', () => {
    if (dragging || playing || Math.abs(strip.scrollLeft - scrolled) < 1) return;
    scrolled = strip.scrollLeft; pos = Math.min(total(), scrolled / pps); show();
  });
  strip.addEventListener('pointerdown', () => pause());

  function pause() {
    player?.stop(); playing = false; play.textContent = '▶'; window.Visor.awake('editor', false);
  }
  function toggle() {
    if (playing) return pause();
    if (pos >= total() - 0.05) go(0);
    playing = true; play.textContent = '❚❚'; window.Visor.awake('editor', true);
    player.play(history.now, pos, t => { pos = t; place(); show(false); }, pause).catch(e => { console.error(e); pause(); });
  }
  const play = button('▶', toggle, 'Reproducir o pausar');
  document.addEventListener('visibilitychange', () => { if (document.hidden) pause(); }, { signal: ending.signal });

  const frameStep = n => {
    pause();
    const { i, frame } = here(), c = clips()[i], bounds = boundsFor(c), f = frame + n;
    if (f < boundAt(bounds, c.in)) return go(startOf(clips(), i) - 1e-4);
    go(f >= boundAt(bounds, c.out) ? startOf(clips(), i + 1) : startOf(clips(), i) + (bounds[f] - c.in) / speedOf(c) + 1e-4);
  };
  const zoom = k => { pps = Math.min(600, Math.max(15, pps * k)); draw(); place(); };
  /* toda herramienta actúa sobre un segmento, que queda elegido y bajo el cursor */
  const edit = change => { const c = current(); selected = c.id; commit(change(c), c.id); };
  const shift = n => edit(c => C.move(clips(), c.id, clips().indexOf(c) + n));
  const set = change => edit(c => clips().map(o => o === c ? { ...c, ...change(c) } : o));
  const choice = (text, on, fn) => { const b = button(text, fn); if (on) b.classList.add('sel'); return b; };
  /* el formato es de todo el video */
  const setFormat = change => { apply(H.commit(history, { ...history.now, format: { ...format(), ...change } })); menu('format'); };
  const split = () => {
    pause();
    const { i, frame } = here(), c = clips()[i];
    selected = null; commit(C.split(clips(), c.id, boundsFor(c)[frame], boundsFor(c)));
  };
  /* los videos nuevos entran detrás del segmento actual y el cursor salta al primero */
  async function addVideos(b) {
    pause();
    const after = current().id, chosen = await pickVideos();
    if (!chosen.length || ending.signal.aborted) return;
    b.disabled = true; result.textContent = 'Leyendo…';
    let next = clips(), last = after, added = null;
    const bad = [];
    for (const file of chosen) {
      const source = await addSource(file);
      if (ending.signal.aborted) return;
      if (!source) { bad.push(file.name); continue; }
      next = C.add(next, fullClip(source), last);
      last = C.newId(next) - 1;
      added ??= last;
      loadStrip(source);
    }
    b.disabled = false; result.textContent = bad.length ? 'No se pudo abrir: ' + bad.join(', ') : '';
    if (!added) return;
    selected = added; commit(next, added);
    go(startOf(clips(), clips().findIndex(c => c.id === added)) + 1e-4);
  }
  const nav = h('nav', { class: 'ed-tools' });
  const menus = {
    '': () => {
      const plus = tool('add', 'Añadir', () => addVideos(plus));
      return [tool('cut', 'Cortar', () => menu('cut')), plus, tool('right', 'Velocidad', () => menu('speed')), tool('split', 'Formato', () => menu('format')), tool('turn', 'Imagen', () => menu('image')), tool('sound', 'Sonido', () => menu('sound'))];
    },
    cut: () => [tool('split', 'Dividir', split),
      tool('trash', 'Borrar', () => commit(C.remove(clips(), current().id))),
      tool('left', 'Mover antes', () => shift(-1)), tool('right', 'Mover después', () => shift(1))],
    speed: () => [0.5, 1, 1.5, 2].map(v => choice(v + '×', speedOf(current()) === v, () => { set(() => ({ speed: v })); menu('speed'); })),
    format: () => [['Original', 0], ['9:16', 9 / 16], ['1:1', 1], ['16:9', 16 / 9]].map(([t, r]) => choice(t, format().ratio === r, () => setFormat({ ratio: r })))
      .concat(choice('Rellenar', format().fill, () => setFormat({ fill: !format().fill }))),
    image: () => [tool('turn', 'Girar', () => set(c => ({ turn: ((c.turn || 0) + 1) % 4 }))), tool('flip', 'Voltear', () => set(c => ({ flip: !c.flip })))],
    sound: () => [tool('sound', 'Silenciar o activar', () => set(c => ({ mute: !c.mute })))],
  };
  let shown = '';
  const menu = name => { shown = name; nav.replaceChildren(...(name ? [tool('left', 'Atrás', () => menu(''))] : []), ...menus[name]()); };
  menu('');
  let link, exporting;
  const save = button('Exportar', async () => {
    if (exporting) return exporting.abort();
    pause();
    exporting = new AbortController();
    const stopOnClose = () => exporting?.abort();
    ending.signal.addEventListener('abort', stopOnClose);
    save.textContent = 'Cancelar'; result.textContent = 'Exportando…';
    window.Visor.awake('editor-export', true);   // si se apaga la pantalla, la codificación se frena
    try {
      const project = history.now, used = new Set(project.clips.map(c => c.input));
      const made = await renderClips(new Map([...sources].map(([id, s]) => [id, s.file])), project,
        { signal: exporting.signal, progress: p => { result.textContent = `Exportando… ${Math.round(p * 100)} %`; } });
      if (link) URL.revokeObjectURL(link);
      link = URL.createObjectURL(made.blob);
      const name = first.name.replace(/\.[^.]+$/, '') + (used.size > 1 ? '-unido.mp4' : '-cortado.mp4');
      mount(result, h('a', { href: link, download: name }, 'Guardar ' + name),
        made.reduced && h('p', {}, `Este teléfono no admite el tamaño completo: salió a ${made.width} × ${made.height}.`));
    } catch (e) {
      if (!exporting.signal.aborted) console.error(e);
      result.textContent = exporting.signal.aborted ? 'Exportación cancelada.' : 'No se pudo exportar: ' + e.message;
    }
    ending.signal.removeEventListener('abort', stopOnClose);
    window.Visor.awake('editor-export', false);
    exporting = null; save.textContent = 'Exportar';
  });
  save.className = 'ed-save';
  head.append(button('↶', () => { apply(H.undo(history)); menu(shown); }, 'Deshacer'),
    button('↷', () => { apply(H.redo(history)); menu(shown); }, 'Rehacer'), save);
  dialog.append(
    h('div', { class: 'ed-bar' }, button('−', () => zoom(0.5), 'Alejar la tira'), button('‹|', () => frameStep(-1), 'Cuadro anterior'),
      play, button('|›', () => frameStep(1), 'Cuadro siguiente'), button('+', () => zoom(2), 'Acercar la tira')),
    h('div', { class: 'ed-line' }, strip),
    nav);
  draw(); go(0);

  /* de una en una, para no abrir varios decodificadores a la vez */
  function loadStrip(source) {
    strips = strips.then(() => loadThumbs(source, () => !ending.signal.aborted,
      () => { if (!dragging) { draw(); if (!playing) place(); } })).catch(e => console.error(e));
  }
    new Set(clips().map(sourceOf)).forEach(loadStrip);
}

window.Visor.actions.register({
  id: 'video-cortar', order: 24, auto: false,
  label: 'Editar video', desc: 'Cortar, unir, girar, cambiar velocidad y formato.',
  accepts: es => window.Visor.all(es, 'video'),
  run,
});

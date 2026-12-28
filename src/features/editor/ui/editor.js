import * as D from '../project/drafts.js';
import { draftsSection, nativeProjects, nativeTools } from './drafts-list.js';
import { diagnose } from '../media/diagnose.js';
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
import { CanvasSink } from 'mediabunny';
import { createStrip, pinch } from './strip.js';
import { svg } from './icons.js';
import { cropScreen } from './crop.js';
import { turned } from '../compose/paint.js';
import { contentBox } from '../project/crop.js';
import { exportPlan } from '../export/quality.js';
import { apart } from '../project/project.js';
import { precutScreen } from './precut.js';
import { orderScreen } from './order.js';
import { exportScreen } from './export-screen.js';
import { renderNative } from '../export/native.js';

/* se abre suelto, fuera del diálogo: el «cancel» del selector sube por el árbol y cerraría el editor */
const pickVideos = () => new Promise(ok => {
  const input = h('input', { type: 'file', accept: 'video/*', multiple: true });
  input.onchange = () => ok([...input.files]);
  input.oncancel = () => ok([]);
  input.click();
});

/* montage: segmentos { which, in, out } ya decididos sobre `files` (la unión del comparador) */
async function run(files, montage, draft, closed) {
  const first = files[0] || { ...draft.sources[0], lastModified: draft.sources[0].mtime };
  const video = h('canvas', { class: 'ed-view' });
  const sources = new Map(), ending = new AbortController();
  let player, playing = false, flush = () => {};
  const time = h('span', { class: 'ed-time' }, 'Leyendo…');
  const track = h('div', { class: 'ed-track' }), strip = h('div', { class: 'ed-strip' }, track);
  const result = h('div', { class: 'ed-result' });
  const dialog = h('dialog', { class: 'ed', 'aria-label': 'Editar video' });
  let close;
  const button = (text, fn, label) => h('button', { type: 'button', onclick: fn, 'aria-label': label || text }, text);
  const tool = (name, text, fn) => {
    const b = button('', fn, text);
    b.innerHTML = `${svg(name)}<span>${text}</span>`;
    return b;
  };
  const iconButton = (name, fn, label) => { const b = button('', fn, label); b.className = 'ed-icon'; b.innerHTML = svg(name); return b; };
  const open = () => {
    dialog.showModal();
    window.Capacitor?.Plugins?.Adentro?.immersive({ on: true });
    close = window.Visor.router.openLayer(() => {
      Promise.resolve(flush()).then(closed); ending.abort(); player?.close(); sources.forEach(s => s.close());
      window.Visor.awake('editor', false); window.Capacitor?.Plugins?.Adentro?.immersive({ on: false }); dialog.close(); dialog.remove();
    });
  };
  dialog.addEventListener('cancel', e => { e.preventDefault(); if (e.target === dialog) close(); });
  document.body.append(dialog);
  const head = h('header', {}, iconButton('back', () => close(), 'Volver'));
  dialog.append(head, video, result, time);
  dialog.classList.add('loading');
  /* si algo falla al abrir se dice aquí mismo, no al salir */
  try {
  open();

  /* abre un archivo como fuente nueva, o devuelve la que ya tiene; null = no se puede editar */
  let why = '';
  const addSource = async (file, id = P.newSourceId(sources.keys())) => {
    const known = [...sources.values()].find(s => P.findFile(P.refOf(s.id, s.file), [file]));
    if (known) return known;
    time.textContent = `Abriendo ${file.name}…`;
    const slow = setTimeout(() => { time.textContent = `Sigo abriendo ${file.name}. Si está en la nube, puede tardar.`; }, 6000);
    try {
      const source = await openSource(id, file);
      if (ending.signal.aborted) { source.close(); return null; }
      sources.set(id, source);
      return source;
    } catch (e) { console.error(e); why = e.message || String(e); return null; }
    finally { clearTimeout(slow); }
  };
  const fullClip = s => C.fullClip(s.id, s.bounds);

  /* lo guardado puede usar otros videos: se buscan entre lo elegido y «Mis archivos» y, si faltan, se piden */
  const key = `ed1|${first.name}|${first.size}|${first.lastModified}` + (montage ? '|unido' : '');
  let saved;
  /* un solo video ya trabajado retoma su borrador más reciente */
  if (!draft && !montage && files.length === 1) draft = (await D.list().catch(() => [])).find(d => P.findFile(d.sources[0], files));
  try { if (!montage) saved = P.load(draft ? { v: 2, ...draft } : JSON.parse(localStorage.getItem(key)), first); } catch {}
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
  for (const file of saved && (draft || files.length === 1) ? [] : files) {
    if (ending.signal.aborted) return;
    const source = await addSource(file);
    if (!source) failed.push(file.name);
    else if (!list.some(c => c.input === source.id)) list = C.add(list, fullClip(source));
  }
  if (ending.signal.aborted) return;
  if (montage && !failed.length) {
    const opened = [];
    for (const file of files) opened.push(await addSource(file));
    list = montage.reduce((all, p) => {
      const s = opened[p.which], out = Math.min(p.out, s.end);
      return out > p.in ? C.add(all, { ...fullClip(s), in: p.in, out }) : all;
    }, []);
  }
  dialog.classList.remove('loading');
  /* informe copiable de cada archivo que no abrió */
  const report = async bad => {
    mount(result, 'Analizando el fallo…');
    const text = (await Promise.all(bad.map(diagnose))).join('\n\n');
    const box = Object.assign(document.createElement('textarea'), { readOnly: true, rows: 12, value: text, className: 'ed-report' });
    const copy = button('Copiar informe', () => { box.select(); document.execCommand('copy'); copy.textContent = 'Copiado'; });
    mount(result, copy, box);
  };
  const broken = files.filter(f => failed.includes(f.name));
  if (!list.length) { time.textContent = 'No se puede editar este video: ' + (why || 'no se pudo leer') + '.'; report(broken.length ? broken : files); return; }
  if (failed.length) result.textContent = 'No se pudo abrir: ' + failed.join(', ');
  if (broken.length) report(broken);
  player = createPlayer(video, sources);

  let history = H.start({ format: saved?.format || P.FORMAT, clips: list });
  const fits = st => st.clips.every(c => c.out <= sources.get(c.input)?.end + 0.001);
  if (saved && draft) history = { ...history, past: draft.past.filter(fits), future: draft.future.filter(fits) };
  let pos = 0, selected = null, pps = 26, undo, redo, scrolled = 0, dragging = false, held = false;
  const sourceOf = c => sources.get(c.input), boundsFor = c => sourceOf(c).bounds;
  let strips = Promise.resolve();
  const clips = () => history.now.clips;
  const format = () => history.now.format;
  const total = () => startOf(clips(), clips().length);
  const here = () => locate(clips(), pos, boundsFor);
  const current = () => clips().find(c => c.id === selected) || clips()[here().i];
  const fmt = t => `${Math.floor(t / 60)}:${(t % 60).toFixed(2).padStart(5, '0')}`;

  const tape = createStrip(strip, track, sourceOf);
  function show(seek = true) {
    const { i, frame } = here(), bounds = boundsFor(clips()[i]);
    const text = `${fmt(pos)} / ${fmt(total())}` + (sources.size > 1 ? ` · ${sourceOf(clips()[i]).file.name}` : '');
    if (time.textContent !== text) time.textContent = text;
    if (seek) player.seek((bounds[frame] + bounds[frame + 1]) / 2, history.now, i);
    return i;
  }
  function place() { strip.scrollLeft = pos * pps; scrolled = strip.scrollLeft; tape.view(); }
  function go(t) { pos = Math.min(total(), Math.max(0, t)); place(); show(); }
  /* al tocar otro segmento la barra salta a su borde más cercano: su último cuadro si quedó atrás, el primero si está adelante */
  function pick(id) {
    selected = selected === id ? null : id;
    const list = clips(), i = list.findIndex(c => c.id === id), from = here().i;
    draw();
    if (selected === null || i === from) return;
    const c = list[i], bounds = boundsFor(c), last = (bounds[boundAt(bounds, c.out) - 1] - c.in) / speedOf(c);
    pause(); go(startOf(list, i) + (i < from ? last : 0) + 1e-4);
  }
  /* recortar el segmento elegido (o el que está bajo la barra) sobre su cuadro actual */
  async function crop() {
    pause();
    const c = current(), source = sourceOf(c), bounds = boundsFor(c);
    const at = here().i === clips().indexOf(c) ? bounds[here().frame] : c.in;
    const sink = new CanvasSink(source.video, { height: Math.min(960, source.height) });
    /* el cuadro en t, ya girado y volteado como se verá */
    const oriented = async (t, from = sink) => {
      const shot = await from.getCanvas(source.zero + t);
      if (!shot) return null;
      const [w, h_] = turned(source, c), k = shot.canvas.height / source.height;
      const frame = h('canvas', { width: Math.round(w * k), height: Math.round(h_ * k) }), g = frame.getContext('2d', { willReadFrequently: true });
      g.translate(frame.width / 2, frame.height / 2); g.scale(c.flip ? -1 : 1, 1); g.rotate((c.turn || 0) * Math.PI / 2);
      g.drawImage(shot.canvas, -shot.canvas.width / 2, -shot.canvas.height / 2);
      return frame;
    };
    const frame = await oriented(at);
    if (!frame || ending.signal.aborted) return;
    const [w, h_] = turned(source, c);
    /* varios momentos del segmento, para no tomar por borde una escena oscura */
    const detect = async () => {
      const frames = [], exact = new CanvasSink(source.video);
      let size;
      for (let n = 0; n < 7; n++) {
        const f = await oriented(c.in + (c.out - c.in) * (n + .5) / 7, exact);
        if (f) { size = [f.width, f.height]; frames.push(f.getContext('2d').getImageData(0, 0, ...size).data); }
      }
      return size && { box: contentBox(frames, ...size), more: contentBox(frames, ...size, { text: true }) };
    };
    /* las medidas que se muestran son las del archivo, no las de esta vista */
    const view = h('canvas', { width: Math.round(w), height: Math.round(h_) });
    view.getContext('2d').drawImage(frame, 0, 0, view.width, view.height);
    cropScreen(dialog, { frame: view, crop: c.crop, detect, apply: rect => set(o => ({ crop: rect || undefined })) });
  }
  function draw(list = clips()) {
    tape.draw(list, pps, c => {
      const block = h('div', { class: 'ed-block' + (c.id === selected ? ' on' : '') + (c.mute ? ' mute' : ''),
        onpointerdown: e => { held = false; hold(e, c.id); }, oncontextmenu: e => e.preventDefault(),
        onclick: () => { if (!held) pick(c.id); } });
      if (c.id === selected) block.dataset.length = lengthOf(c).toFixed(1) + ' s';
      if (c.id === selected) for (const edge of ['in', 'out'])
        block.append(h('i', { class: 'ed-grip ' + edge, onpointerdown: e => drag(e, c.id, edge), onclick: e => e.stopPropagation() }));
      return block;
    });
  }
  /* borrador: se escribe poco después de cada cambio o movimiento, y al salir */
  const id = draft?.id || crypto.randomUUID(), born = draft?.created || Date.now();
  let timer, writing = Promise.resolve();
  const write = () => {
    clearTimeout(timer);
    const { past, now, future } = history, length = total(), at = pos;
    const used = new Set([...past, now, ...future].flatMap(st => st.clips.map(c => c.input)));
    const open = [...sources.values()].filter(s => used.has(s.id));
    let thumb;
    if (video.width) {
      const small = h('canvas', { width: 144, height: Math.round(144 * video.height / video.width) });
      small.getContext('2d').drawImage(video, 0, 0, small.width, small.height);
      thumb = small.toDataURL('image/jpeg', .7);
    }
    writing = writing.then(async () => {
      const refs = [];
      for (const s of open) refs.push(await D.remember(P.refOf(s.id, s.file), s.file));
      const name = (await D.list()).find(d => d.id === id)?.name || first.name.replace(/\.[^.]+$/, '');
      await D.put({ id, name, created: born, updated: Date.now(), sources: refs, format: now.format, clips: now.clips, past, future, pos: at, length, thumb });
      localStorage.removeItem(key);
    }).catch(e => { console.error(e); result.textContent = 'No se pudo guardar el borrador.'; });
    return writing;
  };
  const keep = () => { clearTimeout(timer); timer = setTimeout(write, 400); };
  /* focus: segmento que el cursor debe seguir; sin él, el cursor no cambia de instante */
  function apply(next, focus) {
    pause();
    const { i } = here(), old = clips()[i], offset = old.id === focus ? pos - startOf(clips(), i) : 0;
    history = next;
    if (undo) { undo.disabled = !next.past.length; redo.disabled = !next.future.length; }
    keep();
    const j = clips().findIndex(c => c.id === focus);
    if (j >= 0) pos = startOf(clips(), j) + Math.min(offset, lengthOf(clips()[j]) - 1e-3);
    if (!clips().some(c => c.id === selected)) selected = null;
    draw(); go(pos); keep();
  }
  const commit = (list, focus) => apply(H.commit(history, list === clips() ? history.now : { ...history.now, clips: list }), focus);
  /* arrastrar un borde del bloque elegido; se confirma al soltar */
  function drag(e, id, edge) {
    e.preventDefault(); e.stopPropagation(); pause();
    const before = clips(), c = before.find(x => x.id === id), bounds = boundsFor(c), x0 = e.clientX, first = boundAt(bounds, c[edge]), i0 = before.indexOf(c);
    let next = before, finger = x0, extra = 0, frame = 0;
    dragging = true;
    /* la pestaña no pasa de aquí: al llegar se queda quieta y la tira corre por debajo mientras se siga empujando */
    const box = strip.getBoundingClientRect(), low = Math.min(x0, box.left + 34), high = Math.max(x0, box.right - 34);
    const update = () => {
      const x = Math.min(high, Math.max(low, finger));
      const n = boundAt(bounds, c[edge] + (x - x0 + extra) / pps * speedOf(c)) - first;
      next = C.nudge(before, id, edge, n, bounds);
      const now = next.find(x => x.id === id);
      track.style.marginLeft = (edge === 'in' ? (now.in - c.in) / speedOf(c) * pps : 0) - extra + 'px';
      draw(next);
      const f = boundAt(bounds, now[edge]) - (edge === 'out' ? 1 : 0);
      player.seek((bounds[f] + bounds[f + 1]) / 2, { ...history.now, clips: next }, i0);
      time.textContent = `Dura ${fmt(lengthOf(now))}`;
    };
    /* un paso por cuadro de pantalla mientras el dedo esté más allá del límite; para si no queda nada que quitar */
    const push = () => {
      const beyond = finger > high ? finger - high : finger < low ? finger - low : 0;
      if (!beyond) { frame = 0; return; }
      const was = next.find(x => x.id === id)[edge], step = Math.sign(beyond) * Math.min(6, 1 + Math.abs(beyond) / 8);
      extra += step; update();
      if (next.find(x => x.id === id)[edge] === was && Math.abs(step) >= pps / 20) { extra -= step; update(); }
      frame = requestAnimationFrame(push);
    };
    const moving = ev => { finger = ev.clientX; update(); frame ||= requestAnimationFrame(push); };
    const stop = () => {
      removeEventListener('pointermove', moving); removeEventListener('pointerup', stop); removeEventListener('pointercancel', stop);
      cancelAnimationFrame(frame); dragging = false; track.style.marginLeft = '';
      const i = next.findIndex(x => x.id === id), now = next[i];
      const t = startOf(next, i) + (edge === 'out' ? (bounds[boundAt(bounds, now.out) - 1] - now.in) / speedOf(now) : 0);
      pos = t; commit(next);
    };
    addEventListener('pointermove', moving); addEventListener('pointerup', stop); addEventListener('pointercancel', stop);
  }
  strip.addEventListener('scroll', () => {
    tape.view();
    if (dragging || playing || Math.abs(strip.scrollLeft - scrolled) < 1) return;
    scrolled = strip.scrollLeft; pos = Math.min(total(), scrolled / pps); show(); keep();
  });
  strip.addEventListener('pointerdown', () => pause());

  function pause() {
    const was = playing;
    player?.stop(); playing = false;
    if (was && !document.hidden) player?.prepare(history.now, pos); play.innerHTML = svg('play'); if (was) keep(); window.Visor.awake('editor', false);
  }
  function toggle() {
    if (playing) return pause();
    if (pos >= total() - 0.05) go(0);
    playing = true; play.innerHTML = svg('pause'); window.Visor.awake('editor', true);
    player.play(history.now, pos, t => { pos = t; place(); show(false); }, pause).catch(e => { console.error(e); pause(); });
  }
  const play = iconButton('play', toggle, 'Reproducir o pausar');
  document.addEventListener('visibilitychange', () => { if (document.hidden) { pause(); write(); } }, { signal: ending.signal });

  const frameStep = n => {
    pause();
    const { i, frame } = here(), c = clips()[i], bounds = boundsFor(c), f = frame + n;
    if (f < boundAt(bounds, c.in)) return go(startOf(clips(), i) - 1e-4);
    go(f >= boundAt(bounds, c.out) ? startOf(clips(), i + 1) : startOf(clips(), i) + (bounds[f] - c.in) / speedOf(c) + 1e-4);
  };
  const zoom = k => { pause(); pps = Math.min(400, Math.max(8, pps * k)); draw(); place(); };
  pinch(strip, zoom, ending.signal);
  /* toda herramienta actúa sobre un segmento, que queda elegido y bajo el cursor */
  const edit = change => { const c = current(); selected = c.id; commit(change(c), c.id); };
  const set = change => edit(c => clips().map(o => o === c ? { ...c, ...change(c) } : o));
  const choice = (text, on, fn) => { const b = button(text, fn); if (on) b.classList.add('sel'); return b; };
  /* el formato es de todo el video */
  const setFormat = change => { apply(H.commit(history, { ...history.now, format: { ...format(), ...change } })); menu('format'); };
  const split = () => {
    pause();
    const { i, frame } = here(), c = clips()[i];
    const next = C.split(clips(), c.id, boundsFor(c)[frame], boundsFor(c));
    if (next !== clips()) choose(next, next[i + 1].id);
  };
  /* deja elegido ese bloque y la barra en su primer cuadro */
  function choose(list, id) {
    selected = id; commit(list);
    go(startOf(clips(), clips().findIndex(c => c.id === id)) + 1e-4);
  }
  function precut() {
    pause();
    const c = current(), i = clips().indexOf(c), bounds = boundsFor(c);
    selected = c.id; draw();
    precutScreen(dialog, { clip: c, source: sourceOf(c), fmt,
      preview: f => player.seek((bounds[f] + bounds[f + 1]) / 2, history.now, i),
      apply: (mode, a, b) => { const r = C.precut(clips(), c.id, mode, a, b, bounds); choose(r.clips, r.select); },
      closed: () => show() });
  }
  function order() {
    pause();
    orderScreen(dialog, { clips: clips(), selected: current().id, sourceOf,
      done: (list, id) => { if (!ending.signal.aborted) choose(list, id); } });
  }
  /* mantener pulsado un bloque abre el orden; si el dedo se mueve, es desplazamiento */
  function hold(e, id) {
    const x = e.clientX;
    const cancel = ev => {
      if (ev?.type === 'pointermove' && Math.abs(ev.clientX - x) < 8) return;
      clearTimeout(timer); ['pointermove', 'pointerup', 'pointercancel'].forEach(t => removeEventListener(t, cancel));
    };
    const timer = setTimeout(() => { cancel(); held = true; selected = id; draw(); order(); }, 450);
    ['pointermove', 'pointerup', 'pointercancel'].forEach(t => addEventListener(t, cancel));
  }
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
      return [tool('cut', 'Cortar', () => menu('cut')), tool('crop', 'Recortar', crop), tool('trash', 'Borrar', () => commit(C.remove(clips(), current().id))), tool('speed', 'Velocidad', () => menu('speed')), tool('format', 'Formato', () => menu('format')), tool('turn', 'Imagen', () => menu('image')), tool('sound', 'Sonido', () => menu('sound'))];
    },
    cut: () => [tool('split', 'Dividir', split),
      tool('crop', 'Corte previo', precut), tool('format', 'Ordenar', order)],
    speed: () => [0.5, 1, 1.5, 2].map(v => choice(v + '×', speedOf(current()) === v, () => { set(() => ({ speed: v })); menu('speed'); })),
    format: () => [['Original', 0], ['9:16', 9 / 16], ['1:1', 1], ['16:9', 16 / 9]].map(([t, r]) => choice(t, format().ratio === r, () => setFormat({ ratio: r })))
      .concat(choice('Rellenar', format().fill, () => setFormat({ fill: !format().fill }))),
    image: () => [tool('turn', 'Girar', () => set(c => ({ turn: ((c.turn || 0) + 1) % 4, crop: undefined }))), tool('flip', 'Voltear', () => set(c => ({ flip: !c.flip, crop: undefined })))],
    sound: () => [tool('sound', 'Silenciar o activar', () => set(c => ({ mute: !c.mute })))],
  };
  let shown = '';
  const menu = name => { shown = name; nav.replaceChildren(...(name ? [tool('left', 'Atrás', () => menu(''))] : []), ...menus[name]()); };
  menu('');
  const save = button('Exportar', () => {
    pause();
    const project = history.now, used = new Set(project.clips.map(c => c.input));
    const files = new Map([...sources].map(([id, s]) => [id, s.file]));
    const name = first.name.replace(/\.[^.]+$/, '') + (used.size > 1 ? '-unido.mp4' : '-cortado.mp4');
    const parts = apart(project.clips, first.name);
    const web = (p, options) => renderClips(files, p, { ...options, plan: exportPlan(sources, p, options.quality) });
    /* en la web se codifican uno tras otro; en el APK la cola la lleva el servicio */
    const webApart = async options => {
      const list = [];
      for (const [i, part] of parts.entries()) {
        options.phase(`Exportando video ${i + 1} de ${parts.length}`);
        const made = await web(part, { ...options, progress: p => options.progress((i + p) / parts.length) });
        list.push({ ...made, name: part.name });
      }
      return { list };
    };
    exportScreen(dialog, {
      name,
      blocks: parts.length,
      plan: quality => quality.apart
        ? { bytes: parts.reduce((t, p) => t + exportPlan(sources, p, quality).bytes, 0) }
        : exportPlan(sources, project, quality),
      run: options => window.Capacitor?.isNativePlatform?.()
        ? renderNative(sources, project, name, { ...options, parts: options.quality.apart ? parts : null })
        : options.quality.apart ? webApart(options) : web(project, options),
      again: async () => {
        const chosen = await pickVideos();
        if (!chosen.length || ending.signal.aborted) return;
        close(); run(chosen);
      },
    });
  });
  save.className = 'ed-save';
  head.append(save);
  play.className = 'ed-play';
  const plus = iconButton('add', () => addVideos(plus), 'Añadir video');
  plus.className = 'ed-add';
  undo = iconButton('undo', () => { apply(H.undo(history)); menu(shown); }, 'Deshacer');
  redo = iconButton('redo', () => { apply(H.redo(history)); menu(shown); }, 'Rehacer');
  undo.disabled = !history.past.length; redo.disabled = !history.future.length;
  time.before(
    h('div', { class: 'ed-bar' },
      undo, redo,
      iconButton('prev', () => frameStep(-1), 'Cuadro anterior'), play, iconButton('next', () => frameStep(1), 'Cuadro siguiente'),
      iconButton('zoomout', () => zoom(0.5), 'Alejar la tira'), iconButton('zoomin', () => zoom(2), 'Acercar la tira')),
    nav,
    h('div', { class: 'ed-line' }, strip, plus));
  draw(); go(draft?.pos || 0); flush = write; keep();

  /* de una en una, para no abrir varios decodificadores a la vez */
  function loadStrip(source) {
    strips = strips.then(() => loadThumbs(source, () => !ending.signal.aborted,
      () => tape.view(), () => playing || player.busy())).catch(e => console.error(e));
  }
    sources.forEach(loadStrip);
  } catch (e) {
    console.error('[editor]', e);
    dialog.classList.remove('loading');
    time.textContent = 'No pude abrir el video: ' + (e.message || e);
  }
}

export const openMontage = (files, montage) => run(files, montage);
const resume = async (d, closed) => run(await D.filesOf(d), null, d, closed);
window.Visor.drafts = { section: () => draftsSection(resume) };
window.Visor.nativeTools = nativeTools;
window.Visor.nativeProjects = (...args) => nativeProjects(resume, ...args);
window.Visor.actions.register({
  id: 'video-cortar', order: 24, auto: false,
  label: 'Editar video', desc: 'Cortar, unir, girar, cambiar velocidad y formato.',
  accepts: es => window.Visor.all(es, 'video'),
  run: files => run(files),
});

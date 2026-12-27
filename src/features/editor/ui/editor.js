/* Pantalla de cortes al estilo InShot: cursor fijo y la tira se desliza. Vista previa con <video> (provisional). */
import { h } from '../../../shared/dom.js';
import { frameTimes } from '../../visor/analysis/tracks.js';
import { boundsOf, boundAt } from '../timing/frames.js';
import * as C from '../project/clips.js';
import { locate, startOf, lengthOf, speedOf } from '../timing/timeline.js';
import { Input, BlobSource, CanvasSink, ALL_FORMATS } from 'mediabunny';
import * as H from '../project/history.js';
import { createPlayer } from '../preview/player.js';
import { renderClips } from '../export/render.js';

const ICONS = {
  cut: 'M6 9a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 21a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM8 8l12 10M8 16L20 6',
  turn: 'M20 11a8 8 0 1 0-2 6M20 4v7h-7',
  flip: 'M12 3v18M9 7l-6 10h6zM15 7l6 10h-6z',
  sound: 'M4 9h4l5-4v14l-5-4H4zM17 9l4 6M21 9l-4 6',
  split: 'M12 3v18M8 7H4v10h4M16 7h4v10h-4',
  trash: 'M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13',
  left: 'M20 12H5M11 6l-6 6 6 6',
  right: 'M4 12h15M13 6l6 6-6 6',
};
async function run(files) {
  const file = files[0];
  const video = h('canvas', { class: 'ed-view' });
  let player, playing = false;
  const time = h('span', { class: 'ed-time' }, 'Leyendo…');
  const track = h('div', { class: 'ed-track' }), strip = h('div', { class: 'ed-strip' }, track);
  const dialog = h('dialog', { class: 'ed', 'aria-label': 'Editar video' });
  let close;
  const button = (text, fn, label) => h('button', { type: 'button', onclick: fn, 'aria-label': label || text }, text);
  const tool = (name, text, fn) => {
    const b = button('', fn, text);
    b.innerHTML = `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${ICONS[name]}"/></svg><span>${text}</span>`;
    return b;
  };
  const open = () => { dialog.showModal(); close = window.Visor.router.openLayer(() => { player?.close(); window.Visor.awake('editor', false); dialog.close(); dialog.remove(); }); };
  dialog.addEventListener('cancel', e => { e.preventDefault(); close(); });
  document.body.append(dialog);
  const head = h('header', {}, button('‹', () => close(), 'Volver'));
  dialog.append(head, video, time);
  open();
  let times;
  try { [times, player] = await Promise.all([frameTimes(file), createPlayer(file, video)]); } catch (e) { console.error(e); }
  if (!dialog.isConnected) return player?.close();
  if (!times || !player) { time.textContent = 'No se puede editar este video. Prueba a convertirlo a MP4.'; return; }

  const bounds = boundsOf(times, player.duration), end = bounds.at(-1);
  const key = `ed1|${file.name}|${file.size}|${file.lastModified}`;
  let saved;
  try { saved = JSON.parse(localStorage.getItem(key)); } catch {}
  const valid = Array.isArray(saved) && saved.length && saved.every(c => c.in >= 0 && c.out > c.in && c.out <= end + 0.001);
  let history = H.start(valid ? saved : [C.fullClip('v', bounds)]);
  let pos = 0, selected = null, pps = 60, scrolled = 0, dragging = false;
  const step = Math.max(0.8, end / 120), thumbs = [];
  const clips = () => history.now;
  const total = () => startOf(clips(), clips().length);
  const here = () => locate(clips(), pos, bounds);
  const current = () => clips().find(c => c.id === selected) || clips()[here().i];
  const fmt = t => `${Math.floor(t / 60)}:${(t % 60).toFixed(2).padStart(5, '0')}`;

  function show(seek = true) {
    const { i, frame } = here();
    time.textContent = `${fmt(pos)} / ${fmt(total())}  cuadro ${frame + 1}`;
    if (seek) player.seek((bounds[frame] + bounds[frame + 1]) / 2, clips(), i);
    return i;
  }
  function place() { strip.scrollLeft = pos * pps; scrolled = strip.scrollLeft; }
  function go(t) { pos = Math.min(total(), Math.max(0, t)); place(); show(); }
  function draw(list = clips()) {
    track.replaceChildren(...list.map(c => {
      const block = h('div', { class: 'ed-block' + (c.id === selected ? ' on' : '') + (c.mute ? ' mute' : ''),
        onclick: () => { selected = selected === c.id ? null : c.id; draw(); } });
      block.style.width = lengthOf(c) * pps + 'px';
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
  /* focus: segmento que el cursor debe seguir; sin él, el cursor no cambia de instante */
  function apply(next, focus) {
    pause();
    const { i } = here(), old = clips()[i], offset = old.id === focus ? pos - startOf(clips(), i) : 0;
    history = next;
    try { localStorage.setItem(key, JSON.stringify(clips())); } catch {}
    const j = clips().findIndex(c => c.id === focus);
    if (j >= 0) pos = startOf(clips(), j) + Math.min(offset, lengthOf(clips()[j]) - 1e-3);
    if (!clips().some(c => c.id === selected)) selected = null;
    draw(); go(pos);
  }
  const commit = (list, focus) => apply(H.commit(history, list), focus);
  /* arrastrar un borde del bloque elegido; se confirma al soltar */
  function drag(e, id, edge) {
    e.preventDefault(); e.stopPropagation(); pause();
    const before = clips(), c = before.find(x => x.id === id), x0 = e.clientX, first = boundAt(bounds, c[edge]), i0 = before.indexOf(c);
    let next = before;
    dragging = true;
    const moving = ev => {
      const n = boundAt(bounds, c[edge] + (ev.clientX - x0) / pps * speedOf(c)) - first;
      next = C.nudge(before, id, edge, n, bounds);
      const now = next.find(x => x.id === id);
      draw(next);
      if (edge === 'in') track.style.marginLeft = (now.in - c.in) / speedOf(c) * pps + 'px';
      const f = boundAt(bounds, now[edge]) - (edge === 'out' ? 1 : 0);
      player.seek((bounds[f] + bounds[f + 1]) / 2, next, i0);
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
    player.play(clips(), pos, t => { pos = t; place(); show(false); }, pause).catch(e => { console.error(e); pause(); });
  }
  const play = button('▶', toggle, 'Reproducir o pausar');
  document.addEventListener('visibilitychange', () => { if (document.hidden && dialog.isConnected) pause(); });

  const frameStep = n => {
    pause();
    const { i, frame } = here(), c = clips()[i], f = frame + n;
    if (f < boundAt(bounds, c.in)) return go(startOf(clips(), i) - 1e-4);
    go(f >= boundAt(bounds, c.out) ? startOf(clips(), i + 1) : startOf(clips(), i) + (bounds[f] - c.in) / speedOf(c) + 1e-4);
  };
  const zoom = k => { pps = Math.min(600, Math.max(15, pps * k)); draw(); place(); };
  /* toda herramienta actúa sobre un segmento, que queda elegido y bajo el cursor */
  const edit = change => { const c = current(); selected = c.id; commit(change(c), c.id); };
  const shift = n => edit(c => C.move(clips(), c.id, clips().indexOf(c) + n));
  const set = change => edit(c => clips().map(o => o === c ? { ...c, ...change(c) } : o));
  const choice = (text, on, fn) => { const b = button(text, fn); if (on) b.classList.add('sel'); return b; };
  /* el formato es de todo el video: se guarda en cada segmento y así entra en deshacer y autoguardado */
  const format = change => { commit(clips().map(c => ({ ...c, ...change }))); menu('format'); };
  const nav = h('nav', { class: 'ed-tools' });
  const menus = {
    '': () => [tool('cut', 'Cortar', () => menu('cut')), tool('right', 'Velocidad', () => menu('speed')), tool('split', 'Formato', () => menu('format')), tool('turn', 'Imagen', () => menu('image')), tool('sound', 'Sonido', () => menu('sound'))],
    cut: () => [tool('split', 'Dividir', () => { pause(); const { i, frame } = here(); selected = null; commit(C.split(clips(), clips()[i].id, bounds[frame], bounds)); }),
      tool('trash', 'Borrar', () => commit(C.remove(clips(), current().id))),
      tool('left', 'Mover antes', () => shift(-1)), tool('right', 'Mover después', () => shift(1))],
    speed: () => [0.5, 1, 1.5, 2].map(v => choice(v + '×', speedOf(current()) === v, () => { set(() => ({ speed: v })); menu('speed'); })),
    format: () => [['Original', 0], ['9:16', 9 / 16], ['1:1', 1], ['16:9', 16 / 9]].map(([t, r]) => choice(t, (clips()[0].ratio || 0) === r, () => format({ ratio: r })))
      .concat(choice('Rellenar', clips()[0].fill, () => format({ fill: !clips()[0].fill }))),
    image: () => [tool('turn', 'Girar', () => set(c => ({ turn: ((c.turn || 0) + 1) % 4 }))), tool('flip', 'Voltear', () => set(c => ({ flip: !c.flip })))],
    sound: () => [tool('sound', 'Silenciar o activar', () => set(c => ({ mute: !c.mute })))],
  };
  const menu = name => nav.replaceChildren(...(name ? [tool('left', 'Atrás', () => menu(''))] : []), ...menus[name]());
  menu('');
  const result = h('div', { class: 'ed-result' });
  let link;
  const save = button('Exportar', async () => {
    pause(); save.disabled = true; result.textContent = 'Exportando…';
    try {
      const blob = await renderClips(file, clips(), p => { result.textContent = `Exportando… ${Math.round(p * 100)} %`; });
      if (link) URL.revokeObjectURL(link);
      link = URL.createObjectURL(blob);
      const name = file.name.replace(/\.[^.]+$/, '') + '-cortado.mp4';
      result.replaceChildren(h('a', { href: link, download: name }, 'Guardar ' + name));
    } catch (e) { console.error(e); result.textContent = 'No se pudo exportar: ' + e.message; }
    save.disabled = false;
  });
  head.append(button('↶', () => { apply(H.undo(history)); }, 'Deshacer'),
    button('↷', () => { apply(H.redo(history)); }, 'Rehacer'), save);
  dialog.append(result,
    h('div', { class: 'ed-bar' }, button('−', () => zoom(0.5), 'Alejar la tira'), button('‹|', () => frameStep(-1), 'Cuadro anterior'),
      play, button('|›', () => frameStep(1), 'Cuadro siguiente'), button('+', () => zoom(2), 'Acercar la tira')),
    h('div', { class: 'ed-line' }, strip),
    nav);
  draw(); go(0);

  /* miniaturas de la tira: van apareciendo sin frenar la edición */
  const input = new Input({ source: new BlobSource(file), formats: ALL_FORMATS });
  try {
    const v = await input.getPrimaryVideoTrack(), zero = await v.getFirstTimestamp();
    const sink = new CanvasSink(v, { height: 112 });
    for (let k = 0; k * step < end && dialog.isConnected; k++) {
      const shot = await sink.getCanvas(zero + Math.min(end - 0.05, (k + 0.5) * step));
      if (!shot) continue;
      thumbs[k] = shot.canvas.toDataURL('image/jpeg', 0.6);
      if (!dragging && (k % 4 === 0 || (k + 1) * step >= end)) { draw(); if (!playing) place(); }
    }
  } catch (e) { console.error(e); } finally { input.dispose(); }
}

window.Visor.actions.register({
  id: 'video-cortar', order: 24, auto: false,
  label: 'Editar video', desc: 'Cortar, girar, voltear y silenciar por segmentos.',
  accepts: es => es.length === 1 && window.Visor.is(es[0], 'video'),
  run,
});

/* Pantalla de cortes al estilo InShot: cursor fijo y la tira se desliza. Vista previa con <video> (provisional). */
import { h } from '../../../shared/dom.js';
import { frameTimes } from '../../visor/analysis/tracks.js';
import { boundsOf, boundAt } from '../timing/frames.js';
import * as C from '../project/clips.js';
import { locate, startOf } from '../timing/timeline.js';
import { Input, BlobSource, CanvasSink, ALL_FORMATS } from 'mediabunny';
import * as H from '../project/history.js';
import { renderClips } from '../export/render.js';

const ICONS = {
  split: 'M12 3v18M8 7H4v10h4M16 7h4v10h-4',
  trash: 'M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13',
  left: 'M20 12H5M11 6l-6 6 6 6',
  right: 'M4 12h15M13 6l6 6-6 6',
};
let url;
async function run(files) {
  const file = files[0];
  if (url) URL.revokeObjectURL(url);
  url = URL.createObjectURL(file);
  const video = h('video', { src: url, playsInline: true, preload: 'auto' });
  const time = h('span', { class: 'ed-time' }, 'Leyendo…');
  const track = h('div', { class: 'ed-track' }), strip = h('div', { class: 'ed-strip' }, track);
  const dialog = h('dialog', { class: 'ed', 'aria-label': 'Cortar video' });
  let close;
  const button = (text, fn, label) => h('button', { type: 'button', onclick: fn, 'aria-label': label || text }, text);
  const tool = (name, text, fn) => {
    const b = button('', fn, text);
    b.innerHTML = `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${ICONS[name]}"/></svg><span>${text}</span>`;
    return b;
  };
  const open = () => { dialog.showModal(); close = window.Visor.router.openLayer(() => { video.pause(); dialog.close(); dialog.remove(); }); };
  dialog.addEventListener('cancel', e => { e.preventDefault(); close(); });
  document.body.append(dialog);
  const head = h('header', {}, button('‹', () => close(), 'Volver'));
  dialog.append(head, video, time);
  open();
  const [times] = await Promise.all([frameTimes(file),
    new Promise(ok => { video.onloadedmetadata = video.onerror = ok; })]);
  if (!times || video.error) { time.textContent = 'No se puede editar este video. Prueba a convertirlo a MP4.'; return; }

  const bounds = boundsOf(times, video.duration), end = bounds.at(-1);
  const key = `ed1|${file.name}|${file.size}|${file.lastModified}`;
  let saved;
  try { saved = JSON.parse(localStorage.getItem(key)); } catch {}
  const valid = Array.isArray(saved) && saved.length && saved.every(c => c.in >= 0 && c.out > c.in && c.out <= end + 0.001);
  let history = H.start(valid ? saved : [C.fullClip('v', bounds)]);
  let pos = 0, selected = null, pps = 60, scrolled = 0, playing = -1, dragging = false;
  const step = Math.max(0.8, end / 120), thumbs = [];
  const clips = () => history.now;
  const total = () => startOf(clips(), clips().length);
  const here = () => locate(clips(), pos, bounds);
  const current = () => clips().find(c => c.id === selected) || clips()[here().i];
  const fmt = t => `${Math.floor(t / 60)}:${(t % 60).toFixed(2).padStart(5, '0')}`;

  function show(seek = true) {
    const { i, frame } = here();
    time.textContent = `${fmt(pos)} / ${fmt(total())}  cuadro ${frame + 1}`;
    if (seek) video.currentTime = (bounds[frame] + bounds[frame + 1]) / 2;
    return i;
  }
  function place() { strip.scrollLeft = pos * pps; scrolled = strip.scrollLeft; }
  function go(t) { pos = Math.min(total(), Math.max(0, t)); place(); show(); }
  function draw(list = clips()) {
    track.replaceChildren(...list.map(c => {
      const block = h('div', { class: 'ed-block' + (c.id === selected ? ' on' : ''),
        onclick: () => { selected = selected === c.id ? null : c.id; draw(); } });
      block.style.width = (c.out - c.in) * pps + 'px';
      for (let k = Math.floor(c.in / step); k * step < c.out; k++) {
        const img = h('img', { src: thumbs[k] || 'data:,', alt: '', draggable: false });
        img.style.left = (k * step - c.in) * pps + 'px';
        img.style.width = step * pps + 'px';
        block.append(img);
      }
      if (c.id === selected) for (const edge of ['in', 'out'])
        block.append(h('i', { class: 'ed-grip ' + edge, onpointerdown: e => drag(e, c.id, edge), onclick: e => e.stopPropagation() }));
      return block;
    }));
  }
  function commit(next) {
    history = H.commit(history, next);
    try { localStorage.setItem(key, JSON.stringify(clips())); } catch {}
    if (!clips().some(c => c.id === selected)) selected = null;
    draw(); go(pos);
  }
  /* arrastrar un borde del bloque elegido; se confirma al soltar */
  function drag(e, id, edge) {
    e.preventDefault(); e.stopPropagation(); video.pause();
    const before = clips(), c = before.find(x => x.id === id), x0 = e.clientX, first = boundAt(bounds, c[edge]);
    let next = before;
    dragging = true;
    const moving = ev => {
      const n = boundAt(bounds, c[edge] + (ev.clientX - x0) / pps) - first;
      next = C.nudge(before, id, edge, n, bounds);
      const now = next.find(x => x.id === id);
      draw(next);
      if (edge === 'in') track.style.marginLeft = (now.in - c.in) * pps + 'px';
      const f = boundAt(bounds, now[edge]) - (edge === 'out' ? 1 : 0);
      video.currentTime = (bounds[f] + bounds[f + 1]) / 2;
      time.textContent = `Dura ${fmt(now.out - now.in)}  cuadro ${f + 1}`;
    };
    const stop = () => {
      removeEventListener('pointermove', moving); removeEventListener('pointerup', stop); removeEventListener('pointercancel', stop);
      dragging = false; track.style.marginLeft = '';
      const i = next.findIndex(x => x.id === id), now = next[i];
      const t = startOf(next, i) + (edge === 'out' ? now.out - now.in - (now.out - bounds[boundAt(bounds, now.out) - 1]) : 0);
      pos = t; commit(next);
    };
    addEventListener('pointermove', moving); addEventListener('pointerup', stop); addEventListener('pointercancel', stop);
  }
  strip.addEventListener('scroll', () => {
    if (dragging || playing >= 0 || Math.abs(strip.scrollLeft - scrolled) < 1) return;
    scrolled = strip.scrollLeft; pos = Math.min(total(), scrolled / pps); show();
  });
  strip.addEventListener('pointerdown', () => video.pause());

  /* reproducir salta de un segmento al siguiente */
  function tick() {
    if (playing < 0 || video.paused || !dialog.open) return;
    let c = clips()[playing];
    if (video.currentTime >= c.out - 0.005 || video.ended) {
      c = clips()[++playing];
      if (!c) return video.pause();
      video.currentTime = c.in; video.play();
    }
    pos = startOf(clips(), playing) + Math.max(0, video.currentTime - c.in); place(); show(false);
    requestAnimationFrame(tick);
  }
  async function toggle() {
    if (!video.paused) return video.pause();
    if (pos >= total() - 0.05) go(0);
    playing = here().i;
    await video.play(); tick();
  }
  const play = button('▶', toggle, 'Reproducir o pausar');
  video.onplay = () => { play.textContent = '❚❚'; };
  video.onpause = () => { if (video.ended && clips()[playing + 1]) return; play.textContent = '▶'; playing = -1; };

  const frameStep = n => {
    video.pause();
    const { i, frame } = here(), c = clips()[i], f = frame + n;
    if (f < boundAt(bounds, c.in)) return go(startOf(clips(), i) - 1e-4);
    go(f >= boundAt(bounds, c.out) ? startOf(clips(), i + 1) : startOf(clips(), i) + bounds[f] - c.in + 1e-4);
  };
  const zoom = k => { pps = Math.min(600, Math.max(15, pps * k)); draw(); place(); };
  const shift = n => { const c = current(); commit(C.move(clips(), c.id, clips().indexOf(c) + n)); };

  const result = h('div', { class: 'ed-result' });
  let link;
  const save = button('Exportar', async () => {
    video.pause(); save.disabled = true; result.textContent = 'Exportando…';
    try {
      const blob = await renderClips(file, clips(), p => { result.textContent = `Exportando… ${Math.round(p * 100)} %`; });
      if (link) URL.revokeObjectURL(link);
      link = URL.createObjectURL(blob);
      const name = file.name.replace(/\.[^.]+$/, '') + '-cortado.mp4';
      result.replaceChildren(h('a', { href: link, download: name }, 'Guardar ' + name));
    } catch (e) { console.error(e); result.textContent = 'No se pudo exportar: ' + e.message; }
    save.disabled = false;
  });
  head.append(button('↶', () => { history = H.undo(history); commit(clips()); }, 'Deshacer'),
    button('↷', () => { history = H.redo(history); commit(clips()); }, 'Rehacer'), save);
  dialog.append(result,
    h('div', { class: 'ed-bar' }, button('−', () => zoom(0.5), 'Alejar la tira'), button('‹|', () => frameStep(-1), 'Cuadro anterior'),
      play, button('|›', () => frameStep(1), 'Cuadro siguiente'), button('+', () => zoom(2), 'Acercar la tira')),
    h('div', { class: 'ed-line' }, strip),
    h('nav', { class: 'ed-tools' },
      tool('split', 'Dividir', () => { video.pause(); const { i, frame } = here(); selected = null; commit(C.split(clips(), clips()[i].id, bounds[frame], bounds)); }),
      tool('trash', 'Borrar', () => commit(C.remove(clips(), current().id))),
      tool('left', 'Mover antes', () => shift(-1)), tool('right', 'Mover después', () => shift(1))));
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
      if (!dragging && (k % 8 === 7 || (k + 1) * step >= end)) draw();
    }
  } catch (e) { console.error(e); } finally { input.dispose(); }
}

window.Visor.actions.register({
  id: 'video-cortar', order: 24, auto: false,
  label: 'Cortar video', desc: 'Divide en segmentos y ajusta cada borde cuadro por cuadro.',
  accepts: es => es.length === 1 && window.Visor.is(es[0], 'video'),
  run,
});

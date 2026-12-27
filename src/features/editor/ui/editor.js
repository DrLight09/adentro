/* Pantalla de cortes. La vista previa usa <video> de forma provisional. */
import { h } from '../../../shared/dom.js';
import { frameTimes } from '../../visor/analysis/tracks.js';
import { boundsOf, boundAt } from '../timing/frames.js';
import * as C from '../project/clips.js';
import * as H from '../project/history.js';
import { renderClips } from '../export/render.js';

let url;
async function render(host, files) {
  const file = files[0];
  if (url) URL.revokeObjectURL(url);
  url = URL.createObjectURL(file);
  const video = h('video', { src: url, muted: true, playsInline: true, preload: 'auto' });
  const status = h('p', { role: 'status' }, 'Leyendo los cuadros…');
  const root = h('div', { class: 'ed' }, video, status);
  host.append(root);
  const [times] = await Promise.all([frameTimes(file),
    new Promise(ok => { video.onloadedmetadata = video.onerror = ok; })]);
  if (!times || video.error) { status.textContent = 'No se puede editar este video. Prueba a convertirlo a MP4.'; return; }

  const bounds = boundsOf(times, video.duration), frames = bounds.length - 1;
  /* autoguardado: un archivo se reconoce por nombre, tamaño y fecha */
  const key = `ed1|${file.name}|${file.size}|${file.lastModified}`;
  let saved;
  try { saved = JSON.parse(localStorage.getItem(key)); } catch {}
  const valid = Array.isArray(saved) && saved.length && saved.every(c => c.in >= 0 && c.out > c.in && c.out <= bounds.at(-1) + 0.001);
  let history = H.start(valid ? saved : [C.fullClip('v', bounds)]), selected = history.now[0].id, cursor = 0;
  const apply = next => { history = H.commit(history, next); draw(); };
  const seek = f => {
    cursor = Math.min(frames - 1, Math.max(0, f));
    video.currentTime = (bounds[cursor] + bounds[cursor + 1]) / 2;   // centro del cuadro
    draw();
  };
  const button = (text, fn) => h('button', { type: 'button', class: 'btn', onclick: fn }, text);
  const row = (label, ...items) => h('div', { class: 'ed-row' }, h('span', {}, label), ...items);
  const range = h('input', { type: 'range', min: 0, max: frames - 1, 'aria-label': 'Cuadro', oninput: () => seek(+range.value) });
  const list = h('div', { class: 'ed-clips' });
  /* mueve el extremo y muestra el cuadro que queda en ese borde */
  const trim = (edge, n) => {
    apply(C.nudge(history.now, selected, edge, n, bounds));
    const c = history.now.find(x => x.id === selected);
    seek(boundAt(bounds, c[edge]) - (edge === 'out' ? 1 : 0));
  };
  const undo = button('Deshacer', () => { history = H.undo(history); draw(); });
  const redo = button('Rehacer', () => { history = H.redo(history); draw(); });
  const result = h('div', { class: 'ed-row' });
  let link;
  const save = button('Exportar MP4', async () => {
    const clips = history.now;
    save.disabled = true;
    result.replaceChildren('Exportando…');
    try {
      const blob = await renderClips(file, clips, p => { result.textContent = `Exportando… ${Math.round(p * 100)} %`; });
      if (link) URL.revokeObjectURL(link);
      link = URL.createObjectURL(blob);
      const name = file.name.replace(/\.[^.]+$/, '') + '-cortado.mp4';
      result.replaceChildren(h('a', { class: 'btn primary', href: link, download: name }, 'Guardar ' + name));
    } catch (e) {
      console.error(e);
      result.replaceChildren('No se pudo exportar: ' + e.message);
    }
    save.disabled = false;
  });
  root.append(range,
    row('Cuadro', button('−1', () => seek(cursor - 1)), button('+1', () => seek(cursor + 1)),
      button('Dividir aquí', () => apply(C.split(history.now, selectedAt(), bounds[cursor], bounds)))),
    list,
    row('Inicio', button('−1', () => trim('in', -1)), button('+1', () => trim('in', 1))),
    row('Final', button('−1', () => trim('out', -1)), button('+1', () => trim('out', 1))),
    row('Segmento', button('Antes', () => shift(-1)), button('Después', () => shift(1)),
      button('Quitar', () => apply(C.remove(history.now, selected)))),
    h('div', { class: 'ed-row' }, undo, redo),
    save, result,
    h('p', {}, 'Los cortes se guardan solos. Exportar crea un video nuevo y recomprime; con videos largos puede fallar por memoria.'));

  /* se divide el segmento elegido; si el cursor está fuera de él, el que lo contenga */
  function selectedAt() {
    const inside = c => bounds[cursor] >= c.in && bounds[cursor] < c.out;
    const c = history.now.find(x => x.id === selected && inside(x)) || history.now.find(inside);
    return c?.id;
  }
  const shift = n => apply(C.move(history.now, selected, history.now.findIndex(c => c.id === selected) + n));
  function draw() {
    const clips = history.now;
    try { localStorage.setItem(key, JSON.stringify(clips)); } catch {}
    if (!clips.some(c => c.id === selected)) selected = clips[0].id;
    range.value = cursor;
    status.textContent = `Cuadro ${cursor + 1} de ${frames}`;
    list.replaceChildren(...clips.map((c, i) => {
      const shared = C.sharedFrames(clips, c.id, bounds);
      return h('button', { type: 'button', class: 'btn' + (c.id === selected ? ' primary' : ''), 'aria-pressed': String(c.id === selected),
        onclick: () => { selected = c.id; seek(boundAt(bounds, c.in)); } },
        `${i + 1}: cuadros ${boundAt(bounds, c.in) + 1}–${boundAt(bounds, c.out)}` + (shared ? ` (${shared} repetidos)` : ''));
    }));
    undo.disabled = !history.past.length;
    redo.disabled = !history.future.length;
  }
  seek(0);
}

window.Visor.actions.register({
  id: 'video-cortar', order: 24, auto: false,
  label: 'Cortar video', desc: 'Divide en segmentos y ajusta cada borde cuadro por cuadro.', title: 'Cortar video',
  accepts: es => es.length === 1 && window.Visor.is(es[0], 'video'),
  render,
});

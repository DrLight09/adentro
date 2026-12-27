/* Segmentos del proyecto. Funciones puras: devuelven otra lista, o la misma si no hay cambio.
   Cada segmento lee del original por su cuenta, así que dos pueden compartir cuadros. */
import { boundAt } from '../timing/frames.js';

export const newId = clips => 1 + clips.reduce((m, c) => Math.max(m, c.id), 0);
export const fullClip = (input, bounds) => ({ id: 1, input, in: bounds[0], out: bounds.at(-1) });
export const framesIn = (c, bounds) => boundAt(bounds, c.out) - boundAt(bounds, c.in);
const at = (clips, id) => clips.findIndex(c => c.id === id);

/* divide antes del cuadro que empieza en t */
export function split(clips, id, t, bounds) {
  const i = at(clips, id), c = clips[i];
  if (!c) return clips;
  const cut = bounds[boundAt(bounds, t)];
  if (cut <= c.in || cut >= c.out) return clips;
  return clips.toSpliced(i, 1, { ...c, out: cut }, { ...c, id: newId(clips), in: cut });
}
/* mueve un extremo ('in' u 'out') n cuadros; siempre queda al menos uno */
export function nudge(clips, id, edge, n, bounds) {
  const i = at(clips, id), c = clips[i];
  if (!c) return clips;
  const lo = edge === 'in' ? 0 : boundAt(bounds, c.in) + 1;
  const hi = edge === 'in' ? boundAt(bounds, c.out) - 1 : bounds.length - 1;
  const value = bounds[Math.min(hi, Math.max(lo, boundAt(bounds, c[edge]) + n))];
  return value === c[edge] ? clips : clips.with(i, { ...c, [edge]: value });
}
export const remove = (clips, id) => clips.length > 1 && at(clips, id) >= 0 ? clips.filter(c => c.id !== id) : clips;
export function move(clips, id, to) {
  const i = at(clips, id);
  const j = Math.min(clips.length - 1, Math.max(0, to));
  return i < 0 || i === j ? clips : clips.toSpliced(i, 1).toSpliced(j, 0, clips[i]);
}
/* cuántos cuadros de este segmento aparecen también en otros (se verán más de una vez) */
export function sharedFrames(clips, id, bounds) {
  const c = clips[at(clips, id)];
  if (!c) return 0;
  const others = clips.filter(o => o !== c && o.input === c.input);
  let count = 0;
  for (let f = boundAt(bounds, c.in); f < boundAt(bounds, c.out); f++)
    if (others.some(o => bounds[f] >= o.in && bounds[f] < o.out)) count++;
  return count;
}
/* pone un segmento detrás de after (o al final) con un id nuevo */
export function add(clips, clip, after) {
  const i = at(clips, after);
  return clips.toSpliced(i < 0 ? clips.length : i + 1, 0, { ...clip, id: newId(clips) });
}
/* Corte previo sobre los límites de cuadro a < b. Devuelve { clips, select }; si se parte, queda elegido el de la derecha. */
export function precut(clips, id, mode, a, b, bounds) {
  const i = at(clips, id), c = clips[i];
  const ranges = mode === 'trim' ? [[bounds[a], bounds[b]]]
    : mode === 'cut' ? [[c.in, bounds[a]], [bounds[b], c.out]] : [[c.in, bounds[a]], [bounds[a], c.out]];
  const parts = ranges.filter(([from, to]) => to > from)
    .map(([from, to], k) => ({ ...c, id: k ? newId(clips) : c.id, in: from, out: to }));
  return parts.length ? { clips: clips.toSpliced(i, 1, ...parts), select: parts.at(-1).id } : { clips, select: id };
}

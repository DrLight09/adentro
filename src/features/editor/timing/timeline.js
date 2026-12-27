/* Posición en la tira (segundos del resultado) ↔ segmento y cuadro del original. */
import { boundAt } from './frames.js';

export const speedOf = c => c.speed || 1;
export const lengthOf = c => (c.out - c.in) / speedOf(c);
export const startOf = (clips, i) => clips.slice(0, i).reduce((s, c) => s + lengthOf(c), 0);
export function locate(clips, t, bounds) {
  let i = 0, start = 0;
  while (i < clips.length - 1 && t >= start + lengthOf(clips[i]) - 1e-6) start += lengthOf(clips[i++]);
  const c = clips[i], src = c.in + Math.max(0, t - start) * speedOf(c);
  let f = boundAt(bounds, src);
  if (bounds[f] > src + 1e-6) f--;
  return { i, frame: Math.max(boundAt(bounds, c.in), Math.min(f, boundAt(bounds, c.out) - 1)) };
}
/* Segmentos seguidos en el original se leen de corrido: ahí no hay salto. */
export const runs = clips => clips.reduce((list, c) => {
  const p = list.at(-1);
  if (p && Math.abs(p.out - c.in) < 1e-6 && !p.mute === !c.mute && speedOf(p) === speedOf(c)) p.out = c.out;
  else list.push({ in: c.in, out: c.out, mute: c.mute, speed: speedOf(c), at: p ? p.at + lengthOf(p) : 0 });
  return list;
}, []);

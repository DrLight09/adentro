/* Posición en la tira (segundos del resultado) ↔ segmento y cuadro del original. */
import { boundAt } from './frames.js';

export const startOf = (clips, i) => clips.slice(0, i).reduce((s, c) => s + c.out - c.in, 0);
export function locate(clips, t, bounds) {
  let i = 0, start = 0;
  while (i < clips.length - 1 && t >= start + clips[i].out - clips[i].in - 1e-6) start += clips[i].out - clips[i++].in;
  const c = clips[i], src = c.in + Math.max(0, t - start);
  let f = boundAt(bounds, src);
  if (bounds[f] > src + 1e-6) f--;
  return { i, frame: Math.max(boundAt(bounds, c.in), Math.min(f, boundAt(bounds, c.out) - 1)) };
}

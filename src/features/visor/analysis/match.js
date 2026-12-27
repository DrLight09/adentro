/* ¿Dos archivos muestran lo mismo? Solo compara firmas ya calculadas: no toca el DOM. */
import { ncc, colorDistance, flip } from './signature.js';

/* La firma ya iguala las proporciones, así que un video estirado o aplastado se puede comparar; a cambio se le
   exige más parecido. Devuelve la exigencia que toca, o null si la forma es demasiado distinta. */
export function forShape(a, b, level) {
  const off = Math.abs(Math.log((a.w / a.h) / (b.w / b.h)));
  if (off > Math.log(1.35)) return null;
  if (!(off > .05)) return level;
  const up = x => x + (1 - x) * .4;
  return { video: up(level.video), image: up(level.image), color: level.color * .8 };
}

const flipped = new WeakMap();
const mirror = it => flipped.get(it.s) || flipped.set(it.s, { ...it, s: it.s.map(x => ({ ...x, f: flip(x.f) })), e: it.e.map(x => ({ ...x, f: flip(x.f) })) }).get(it.s);

/* exigencia: parecido mínimo en video y en foto, y diferencia de color tolerada (0–255) */
export const LEVELS = {
  strict: { video: .95, image: .98, color: 10 },
  normal: { video: .9, image: .95, color: 18 },
  loose: { video: .84, image: .9, color: 30 },
};

/* Cada candidato es un conjunto de pares de fotogramas que se corresponderían si el contenido fuera el mismo:
   mismos instantes absolutos (el corto dentro del largo), inicio desplazado ±3 s o final desplazado. */
export function align(a, b) {
  const out = [], byTime = new Map(b.s.map(x => [x.t, x.f]));
  const put = (kind, list, shared, shift) => out.push({ kind, shift, shared: Math.max(0, shared), pairs: list.filter(([x, y]) => x && y) });
  put('mismos instantes', a.s.map(x => [x.f, byTime.get(x.t)]), Math.min(a.duration, b.duration), 0);
  if (a.video) {
    for (let sh = -3; sh <= 3; sh++) if (sh) put('inicio desplazado', a.s.filter(x => x.t < 8).map(x => [x.f, byTime.get(x.t + sh)]), Math.min(a.duration, b.duration - sh) - Math.max(0, -sh), sh);
    for (let sh = -2; sh <= 2; sh++) put('final', a.e.map(x => [x.f, b.e[x.k + sh]?.f]), Math.min(a.duration, b.duration), sh);
  }
  return out;
}

function judge({ pairs, kind, shared, shift }, a, level) {
  const need = a.video ? (a.duration <= 20 ? 3 : 4) : 1, threshold = a.video ? level.video : level.image;
  if (pairs.length < need) return null;
  const maxFail = Math.floor(pairs.length * .15);
  if (pairs.reduce((t, [x, y]) => t + colorDistance(x, y), 0) / pairs.length > level.color) return null;
  let fail = 0, sum = 0;
  for (const [x, y] of pairs) { const q = ncc(x, y); sum += q; if (q < threshold && ++fail > maxFail) return null; }
  if (pairs.length > 2) {   // si todos los fotogramas son casi iguales entre sí, no hay evidencia
    let diff = 0;
    for (let i = 1; i < pairs.length; i++) if (ncc(pairs[i][0], pairs[i - 1][0]) < .97) diff++;
    if (diff < 2) return null;
  }
  return { sim: sum / pairs.length, n: pairs.length, kind, shared, shift };
}

export function matchPair(a, b, level = LEVELS.normal) {
  if (a.video !== b.video) return null;
  const rules = forShape(a, b, level);
  if (!rules) return null;
  const hit = compare(a, b, rules);
  if (hit) return hit;
  const seen = compare(a, mirror(b), rules);   // en espejo solo si del derecho no coincide
  if (seen) return { ...seen, mirrored: true };
  const quiet = still(a, b, rules);
  if (quiet) return quiet;
  const turned = still(a, mirror(b), rules);
  return turned && { ...turned, mirrored: true };
}

/* Misma duración y todo lo legible coincide, pero la imagen cambia tan poco (o es tan oscura) que la firma no
   lo demuestra. No se acepta ni se descarta aquí: queda marcado para la prueba fina (fine.js). */
function still(a, b, level) {
  if (!a.video || Math.abs(a.duration - b.duration) > .5) return null;
  const { pairs } = align(a, b)[0];
  const ok = pairs.every(([x, y]) => ncc(x, y) >= level.video && colorDistance(x, y) <= level.color);
  return ok ? { still: true, sim: pairs.length ? pairs.reduce((t, [x, y]) => t + ncc(x, y), 0) / pairs.length : 1, n: pairs.length } : null;
}

function compare(a, b, level) {
  let best = null;
  for (const c of align(a, b)) {
    const r = judge(c, a, level);
    if (r && (!best || r.n > best.n || (r.n === best.n && r.sim > best.sim))) best = r;
  }
  return best;
}

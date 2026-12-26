/* Tramo compartido entre dos videos, esté donde esté (final de uno con inicio del otro, o en medio).
   findShared compara firmas tomadas cada «step» segundos; la lectura de los videos va aparte. */
import { ncc, colorDistance, signatureOf, flip } from './signature.js';
import { waitFor, seekTo, VERSION } from './probe.js';

const STEP = 2;

export function findShared(a, b, step) {
  const same = (x, y) => !!x && !!y && ncc(x, y) >= .85 && colorDistance(x, y) <= 30;
  let best = null;
  for (let d = 1 - b.length; d < a.length; d++) {
    let first = -1, last = -1, hits = 0, varied = 0, prev = null, miss = 0;
    const close = () => {
      /* un tramo corto, lleno de huecos o sin cambios (imagen quieta) no prueba nada */
      if (hits >= 5 && varied >= 3 && hits / (last - first + 1) >= .7 && (!best || hits > best.hits)) best = { hits, a: first * step, b: (first - d) * step, length: (last - first) * step };
      first = -1; hits = 0; varied = 0; prev = null; miss = 0;
    };
    for (let i = Math.max(0, d); i < a.length && i - d < b.length; i++) {
      if (same(a[i], b[i - d])) {
        if (first < 0) first = i;
        last = i; hits++; miss = 0;
        if (prev && ncc(prev, a[i]) < .97) varied++;
        prev = a[i];
      } else if (first >= 0 && ++miss > 2) close();
    }
    close();
  }
  return best;
}

/* también en espejo: se queda con el tramo que más coincida */
export function findEither(a, b, step) {
  const straight = findShared(a, b, step), turned = findShared(a, b.map(flip), step);
  return turned && (!straight || turned.hits > straight.hits) ? { ...turned, mirrored: true } : straight;
}

async function read(item, step, stopped, progress) {
  const v = Object.assign(document.createElement('video'), { muted: true, preload: 'auto' }), url = URL.createObjectURL(item.file);
  try {
    const ready = waitFor(v, 'loadeddata'); v.src = url; await ready;
    const out = [];
    for (let t = 0; t < item.duration - .2; t += step) {
      if (stopped()) return null;
      await seekTo(v, t).catch(() => {});
      out.push(signatureOf(v));
      progress();
    }
    return out;
  } finally { v.removeAttribute('src'); v.load(); URL.revokeObjectURL(url); }
}

/* la lectura de cada video es lo lento: se hace una vez y queda guardada */
async function timeline(item, stopped, progress) {
  const f = item.file, store = globalThis.Visor?.analysis, key = `timeline${VERSION}|${f.name}|${f.size}|${f.lastModified}`;
  const saved = await store?.get(key).catch(() => null);
  if (saved) { saved.forEach(progress); return saved; }
  const out = await read(item, STEP, stopped, progress);
  if (out) await store?.put(key, out).catch(e => console.warn('[tramos]', e));
  return out;
}
const count = item => Math.ceil(item.duration / STEP);

export async function sharedPart(x, y, { stopped = () => false, progress = () => {} } = {}) {
  let done = 0;
  const tick = () => progress(Math.min(1, ++done / (count(x) + count(y))));
  const a = await timeline(x, stopped, tick), b = a && await timeline(y, stopped, tick);
  return b ? findEither(a, b, STEP) : null;
}

/* Todos contra todos. «skip» evita las parejas que ya son duplicados. */
export async function sharedAmong(videos, { skip = () => false, stopped = () => false, progress = () => {} } = {}) {
  const total = videos.reduce((n, v) => n + count(v), 0), lines = [], found = [];
  let done = 0, failed = 0;
  for (const item of videos) {
    const line = await timeline(item, stopped, () => progress(Math.min(1, ++done / total))).catch(() => (failed++, []));
    if (!line) return null;
    lines.push(line);
  }
  for (let i = 0; i < videos.length; i++) for (let j = i + 1; j < videos.length; j++) {
    if (stopped()) return null;
    if (skip(videos[i], videos[j])) continue;
    await new Promise(ok => setTimeout(ok));   // la pantalla respira entre parejas
    const part = findEither(lines[i], lines[j], STEP);
    if (part) found.push({ x: videos[i], y: videos[j], ...part });
  }
  return { found, failed };
}

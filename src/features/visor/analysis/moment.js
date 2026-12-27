/* «Mismo momento» entre dos videos. El resultado se recuerda mientras la app siga abierta. */
import { findOffset } from './offset.js';
import { signatureOf, flip } from './signature.js';
import { sharedPart } from './overlap.js';
import { waitFor, seekTo } from './probe.js';

const memo = new WeakMap();   // archivo A -> archivo B -> promesa
export const needsMoment = (a, b) => a.video && b.video && !a.unreadable && !b.unreadable && Math.abs(a.duration - b.duration) > .5;

async function sampler(file, turned) {
  const v = Object.assign(document.createElement('video'), { muted: true, preload: 'auto' }), url = URL.createObjectURL(file);
  const free = () => { v.removeAttribute('src'); v.load(); URL.revokeObjectURL(url); };
  try { const ready = waitFor(v, 'loadeddata'); v.src = url; await ready; } catch (e) { free(); throw e; }
  return { free, async at(t) { await seekTo(v, Math.max(0, Math.min(t, v.duration - .05))); const f = signatureOf(v); return turned ? flip(f) : f; } };
}

async function search(a, b, progress) {
  /* las referencias salen del corto: así existen también en el largo */
  const swap = b.duration < a.duration, short = swap ? b : a, long = swap ? a : b, extra = long.duration - short.duration;
  const s = await sampler(short.file);
  let l, best = null;
  try {
    l = await sampler(long.file, !!a.turned !== !!b.turned);
    /* primero cerca del inicio (rápido); si no, por todo el video largo */
    for (const to of extra > 12 ? [15, extra + 3] : [15]) {
      for (const part of [.5, .2, .8]) {
        const r = await findOffset({ sampleA: s.at, sampleB: l.at, at: Math.max(0, Math.min(short.duration * part, short.duration - 4)),
          durationA: short.duration, durationB: long.duration, from: -15, to, progress });
        if (!r.error && (!best || r.quality > best.quality)) best = r;
        if (best?.quality >= .97) break;
      }
      if (best?.quality >= .9) break;
    }
  } finally { s.free(); l?.free(); }
  return best && { offset: swap ? -best.offset || 0 : best.offset, quality: best.quality };
}

export function sameMoment(a, b, { progress = () => {}, force = false } = {}) {
  const byTurn = memo.get(a.file) || memo.set(a.file, [new Map(), new Map()]).get(a.file);
  const map = byTurn[+(!!a.turned !== !!b.turned)];
  let job = !force && map.get(b.file);
  if (!job) {
    const listeners = new Set();
    job = { listeners, result: search(a, b, p => listeners.forEach(fn => fn(p))) };
    map.set(b.file, job);
    job.result.catch(() => map.delete(b.file));   // un fallo del navegador se reintenta
  }
  job.listeners.add(progress);
  return job.result;
}

/* Cuando lo rápido no basta: busca en todo el video (también si solo comparten un trozo) y luego afina. */
export async function findAnywhere(a, b, { progress = () => {}, stopped = () => false } = {}) {
  const part = await sharedPart(a, b, { stopped, progress: p => progress(p * .8) });
  if (!part || stopped()) return null;
  const coarse = part.b - part.a, x = await sampler(a.file);
  let y, best = null;
  try {
    y = await sampler(b.file, !!a.turned !== !!b.turned !== !!part.mirrored);
    for (const at of [.5, .25, .75]) {
      const r = await findOffset({ sampleA: x.at, sampleB: y.at, at: part.a + part.length * at, durationA: a.duration, durationB: b.duration,
        from: coarse - 3, to: coarse + 3, progress: p => progress(.8 + p * .2) });
      if (!r.error && (!best || r.quality > best.quality)) best = r;
      if (best?.quality >= .97) break;
    }
  } finally { x.free(); y?.free(); }
  return best && { offset: best.offset, quality: best.quality, mirrored: part.mirrored };
}

/* adelanta el trabajo de cada grupo de duplicados, de uno en uno y sin competir con otro análisis */
let round = 0;
export async function prepareMoments(pairs, busy) {
  const mine = ++round;
  for (const [a, b] of pairs) {
    while (busy() && mine === round) await new Promise(r => setTimeout(r, 1000));
    if (mine !== round) return;
    await sameMoment(a, b).catch(() => {});
  }
}

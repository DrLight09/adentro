/* Deshacer y rehacer sobre estados inmutables. */
export const start = state => ({ past: [], now: state, future: [] });
export const commit = (h, next, limit = 200) =>
  next === h.now ? h : { past: [...h.past, h.now].slice(-limit), now: next, future: [] };
export const undo = h => h.past.length ? { past: h.past.slice(0, -1), now: h.past.at(-1), future: [h.now, ...h.future] } : h;
export const redo = h => h.future.length ? { past: [...h.past, h.now], now: h.future[0], future: h.future.slice(1) } : h;

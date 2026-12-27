/* Cortes por fotograma. bounds = inicio de cada cuadro y, al final, donde termina el último.
   Un corte guarda instantes exactos; el final (out) no se incluye. */
export function boundsOf(times, duration) {
  const n = times.length, last = times[n - 1];
  const end = duration > last ? duration : last + (last - times[n - 2] || 1 / 30);
  return [...times, end];
}
/* índice del límite más cercano a t */
export function boundAt(bounds, t) {
  let a = 0, b = bounds.length - 1;
  while (a < b) { const m = (a + b) >> 1; if (bounds[m] < t) a = m + 1; else b = m; }
  return a && t - bounds[a - 1] <= bounds[a] - t ? a - 1 : a;
}

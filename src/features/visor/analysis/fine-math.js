/* Cálculos de la prueba fina, sin DOM. Imágenes: grises de 128×128. */
/* mayor diferencia media entre zonas de 8×8, quitando el cambio global de brillo: un gesto o un texto distinto
   se concentra en una zona; el ruido de recomprimir se reparte y queda bajo */
export function worstBlock(a, b, mirrored = false) {
  const at = i => mirrored ? i - (i % 128) + 127 - (i % 128) : i;
  let shift = 0;
  for (let i = 0; i < a.length; i++) shift += a[i] - b[i];
  shift /= a.length;
  const sums = new Float64Array(256);
  for (let i = 0; i < a.length; i++) sums[(i >> 10) * 16 + ((i % 128) >> 3)] += Math.abs(a[i] - b[at(i)] - shift);
  return Math.max(...sums) / 64;
}
/* 0 = el volumen sube y baja igual; 1 = nada que ver (o solo uno tiene audio) */
export function envelopeGap(a, b) {
  if (a === undefined || b === undefined) return 0;   // audio ilegible: decide la imagen
  if (!a || !b) return a === b ? 0 : 1;
  let diff = 0, total = 0;
  for (let i = 0; i < a.length; i++) { diff += Math.abs(a[i] - b[i]); total += a[i] + b[i]; }
  return total > .01 ? diff / total : 0;
}
const LIMITS = [[.95, 7], [.9, 10], [0, 14]];   // según la exigencia de video
export function judgeFine({ blocks, sound, detail }, level) {
  if (!detail && !sound) return detail;   // todo negro o liso: no hay nada que demuestre que es lo mismo
  const limit = LIMITS.find(([min]) => level.video >= min)[1];
  return sound < .15 && blocks.filter(x => x > limit).length <= 1;
}

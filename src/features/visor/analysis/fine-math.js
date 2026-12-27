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
/* 0 = el volumen sube y baja igual; 1 = nada que ver (o solo uno tiene audio).
   Cada tramo de `segment` medidas se compara en ventanas de `window`, probando desfases de hasta `maxLag`:
   recomprimir (sobre todo a 8 kHz) puede correr el sonido unas décimas sin que sea otro. */
export function envelopeGap(a, b, { segment = a?.length, window = 1, maxLag = 0 } = {}) {
  if (a === undefined || b === undefined) return 0;   // audio ilegible: decide la imagen
  if (!a || !b) return a === b ? 0 : 1;
  const level = (v, from) => { let s = 0; for (let i = from; i < from + window; i++) s += v[i] * v[i]; return Math.sqrt(s / window); };
  let best = 1;
  for (let lag = -maxLag; lag <= maxLag; lag++) {
    let diff = 0, total = 0;
    for (let start = 0; start < a.length; start += segment)
      for (let i = Math.max(0, -lag); i + window <= segment - Math.max(0, lag); i += window) {
        const x = level(a, start + i), y = level(b, start + i + lag);
        diff += Math.abs(x - y); total += x + y;
      }
    best = Math.min(best, total > .01 ? diff / total : 0);
  }
  return best;
}
/* según la exigencia de video: [exigencia mínima, diferencia por zona, la misma si además el sonido es casi idéntico].
   Solo Flexible se ablanda: una copia reescalada o enfocada cambia mucho los bordes. */
const LIMITS = [[.95, 7, 7], [.9, 10, 10], [0, 14, 22]];
export function judgeFine({ blocks, sound, detail, heard }, level) {
  if (!detail && !sound) return detail;   // todo negro o liso: no hay nada que demuestre que es lo mismo
  const [, base, backed] = LIMITS.find(([min]) => level.video >= min);
  const limit = heard && sound < .08 ? backed : base;
  return sound < .15 && blocks.filter(x => x > limit).length <= 1;
}

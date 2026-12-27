/* Cálculos de la prueba fina, sin DOM. Imágenes: grises de 128×128. */
/* Diferencia media de cada zona de 8×8 (256 zonas), quitando el cambio global de brillo. Se suaviza antes y cada
   zona puede correrse 2 px: una copia reescalada, enfocada o mínimamente recortada cambia todos los bordes sin ser
   otra imagen. Un gesto o un texto distinto no se explica corriendo la zona. */
const SIDE = 128, clamp = v => v < 0 ? 0 : v > SIDE - 1 ? SIDE - 1 : v;
function soften(f, mirrored) {
  const out = new Float32Array(f.length);
  for (let y = 0; y < SIDE; y++) for (let x = 0; x < SIDE; x++) {
    let sum = 0;
    for (let dy = -1; dy <= 1; dy++) for (let dx = -1; dx <= 1; dx++) {
      const column = clamp(x + dx);
      sum += f[clamp(y + dy) * SIDE + (mirrored ? SIDE - 1 - column : column)];
    }
    out[y * SIDE + x] = sum / 9;
  }
  return out;
}
export function zoneErrors(first, second, mirrored = false) {
  const a = soften(first), b = soften(second, mirrored);
  let light = 0;
  for (let i = 0; i < a.length; i++) light += a[i] - b[i];
  light /= a.length;
  return Array.from({ length: 256 }, (_, zone) => {
    const left = (zone % 16) * 8, top = (zone >> 4) * 8;
    let best = Infinity;
    for (let sy = -2; sy <= 2; sy++) for (let sx = -2; sx <= 2; sx++) {
      let sum = 0;
      for (let y = top; y < top + 8; y++) for (let x = left; x < left + 8; x++)
        sum += Math.abs(a[y * SIDE + x] - b[clamp(y + sy) * SIDE + clamp(x + sx)] - light);
      best = Math.min(best, sum / 64);
    }
    return best;
  });
}
export const worstBlock = (a, b, mirrored = false) => Math.max(...zoneErrors(a, b, mirrored));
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

/* Firma de un fotograma: 16×16 en gris, restando la media y normalizando (la correlación no cambia con brillo ni contraste). */
/* color medio de cada cuarto: dos imágenes con la misma luz pero otro color no son la misma */
function colorOf(rgba) {
  const c = new Array(12).fill(0);
  for (let i = 0; i < 256; i++) {
    const q = (i % 16 >= 8) + 2 * (i >= 128);
    for (let k = 0; k < 3; k++) c[q * 3 + k] += rgba[i * 4 + k] / 64;
  }
  return c.map(Math.round);
}
export const colorDistance = (a, b) => a.c && b.c ? a.c.reduce((t, v, i) => t + Math.abs(v - b.c[i]), 0) / 12 : 0;

export function signatureOfPixels(rgba) {
  const g = new Float32Array(256);
  let mean = 0;
  for (let i = 0; i < 256; i++) { g[i] = rgba[i * 4] * .3 + rgba[i * 4 + 1] * .59 + rgba[i * 4 + 2] * .11; mean += g[i]; }
  mean /= 256;
  let sq = 0, max = 0;
  for (let i = 0; i < 256; i++) { g[i] -= mean; sq += g[i] * g[i]; max = Math.max(max, Math.abs(g[i])); }
  if (Math.sqrt(sq / 256) < 8) return null;   // liso (negro o un solo tono): no sirve para comparar
  const v = new Int8Array(256), k = 127 / max;
  let n = 0;
  for (let i = 0; i < 256; i++) { v[i] = Math.round(g[i] * k); n += v[i] * v[i]; }
  return { v, n: Math.sqrt(n), c: colorOf(rgba) };
}

/* Se reduce por mitades hasta un tamaño fijo. Reducir de golpe a 16×16 se salta píxeles, y una copia más
   pequeña o más comprimida de la misma foto dejaba de parecerse. */
const layers = [];
function draw(i, source, width, height) {
  const c = layers[i] ||= document.createElement('canvas');
  c.width = width; c.height = height;
  const g = c.getContext('2d', { willReadFrequently: width === 16 });
  g.imageSmoothingQuality = 'high';
  g.drawImage(source, 0, 0, width, height);
  return c;
}
export function signatureOf(source) {
  let w = source.videoWidth || source.naturalWidth || source.width || 256, h = source.videoHeight || source.naturalHeight || source.height || 256;
  let i = 0, last = source;
  while (w > 512 || h > 512) { w = Math.ceil(w / 2); h = Math.ceil(h / 2); last = draw(i++, last, w, h); }
  for (const n of [256, 128, 64, 32, 16]) last = draw(i++, last, n, n);
  return signatureOfPixels(last.getContext('2d').getImageData(0, 0, 16, 16).data);
}

/* la firma vista en un espejo, sin volver a leer el archivo */
const flips = new WeakMap();
export function flip(f) {
  if (!f) return f;
  let out = flips.get(f);
  if (!out) {
    const v = new Int8Array(256);
    for (let i = 0; i < 256; i++) v[i] = f.v[i - (i % 16) + 15 - (i % 16)];
    out = { v, n: f.n, c: f.c && [1, 0, 3, 2].flatMap(q => f.c.slice(q * 3, q * 3 + 3)) };
    flips.set(f, out);
  }
  return out;
}

export function ncc(a, b) {
  let d = 0;
  for (let i = 0; i < 256; i++) d += a.v[i] * b.v[i];
  return d / (a.n * b.n);
}

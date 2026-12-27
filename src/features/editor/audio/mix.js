/* Audio de varios archivos en uno: mismos canales y misma frecuencia para todos. Sin DOM. */

/* channels: un Float32Array por canal. 5.1 se mezcla (la voz va en el canal central y no debe perderse). */
export function toLayout(channels, count) {
  if (channels.length === count) return channels;
  if (channels.length >= 6) {
    const [l, r, c, , sl, sr] = channels, k = Math.SQRT1_2;
    const side = (a, b) => a.map((v, i) => (v + k * c[i] + k * b[i]) / (1 + 2 * k));
    channels = [side(l, sl), side(r, sr)];
    if (count === 2) return channels;
  }
  if (count === 1) return [channels.length > 1 ? channels[0].map((v, i) => (v + channels[1][i]) / 2) : channels[0]];
  return Array.from({ length: count }, (_, i) => channels[Math.min(i, channels.length - 1)]);
}

/* length muestras leyendo data desde la posición start, avanzando step (interpolación lineal).
   step distinto de 1 = otra frecuencia u otra velocidad (la velocidad cambia el tono). */
export function resample(data, start, step, length) {
  const out = new Float32Array(length), last = data.length - 1;
  for (let j = 0; j < length; j++) {
    const p = Math.min(last, Math.max(0, start + j * step)), i = Math.floor(p), f = p - i;
    out[j] = f ? data[i] * (1 - f) + data[i + 1] * f : data[i];
  }
  return out;
}

/* Qué muestras de la salida cubre un trozo decodificado. rel = su inicio respecto al inicio del segmento (s). */
export function span({ start, end, written }, rel, duration, speed, rate) {
  const at = t => start + Math.ceil(t / speed * rate - 1e-6);
  const first = Math.max(written, at(rel));
  return [first, Math.max(first, Math.min(end, at(rel + duration)))];
}

/* Prueba fina para videos en los que la firma de 16×16 no basta (imagen casi quieta u oscura):
   compara por zonas varios cuadros a 128 px y el volumen del sonido en el tiempo. No mira el peso del archivo. */
import { Input, BlobSource, AudioBufferSink, ALL_FORMATS } from 'mediabunny';
import { waitFor, seekTo } from './probe.js';
import { worstBlock, envelopeGap, judgeFine } from './fine-math.js';

async function pictures(file, times, pause) {
  const v = Object.assign(document.createElement('video'), { muted: true, preload: 'auto' }), url = URL.createObjectURL(file);
  const make = n => Object.assign(document.createElement('canvas'), { width: n, height: n }).getContext('2d', { willReadFrequently: n === 128 });
  const steps = [512, 256, 128].map(make);   // por mitades: reducir de golpe inventa diferencias
  try {
    const ready = waitFor(v, 'loadeddata'); v.src = url; await ready;
    const out = [];
    for (const t of times) {
      await pause();
      await seekTo(v, t);
      steps.reduce((from, g) => { g.drawImage(from, 0, 0, g.canvas.width, g.canvas.height); return g.canvas; }, v);
      const rgba = steps[2].getImageData(0, 0, 128, 128).data;
      out.push(Float32Array.from({ length: 16384 }, (_, i) => rgba[i * 4] * .3 + rgba[i * 4 + 1] * .59 + rgba[i * 4 + 2] * .11));
    }
    return out;
  } finally { v.removeAttribute('src'); v.load(); URL.revokeObjectURL(url); }
}

/* volumen cada 100 ms en 2 s a partir de cada instante; null = sin audio, undefined = no se puede leer */
async function loudness(file, times) {
  const input = new Input({ source: new BlobSource(file), formats: ALL_FORMATS });
  try {
    const track = await input.getPrimaryAudioTrack();
    if (!track) return null;
    if (!await track.canDecode()) return undefined;
    const zero = await input.getFirstTimestamp(), sink = new AudioBufferSink(track), out = [];
    for (const t of times) {
      const sum = new Float64Array(20), count = new Float64Array(20);
      for await (const { buffer, timestamp } of sink.buffers(zero + t, zero + t + 2)) {
        const data = buffer.getChannelData(0);
        for (let i = 0; i < data.length; i++) {
          const k = Math.floor((timestamp - zero - t + i / buffer.sampleRate) * 10);
          if (k >= 0 && k < 20) { sum[k] += data[i] * data[i]; count[k]++; }
        }
      }
      out.push(...sum.map((s, k) => Math.sqrt(s / (count[k] || 1))));
    }
    return out;
  } catch { return undefined; } finally { input.dispose(); }
}

const memo = new WeakMap();   // las medidas no dependen de la exigencia: cada pareja se lee una vez
/* true / false; null = no se pudo leer (se reintenta) */
export async function fineMatch(a, b, level, options) {
  const found = await measure(a, b, options);
  return found && judgeFine(found, level);
}
export async function measure(a, b, { mirrored = false, pause = async () => {} } = {}) {
  const byFile = memo.get(a.file) || memo.set(a.file, new WeakMap()).get(a.file);
  const sides = byFile.get(b.file) || byFile.set(b.file, []).get(b.file);
  let found = sides[+mirrored];
  if (!found) {
    try {
      const D = Math.min(a.duration, b.duration), times = [.03, .2, .4, .6, .8, .95].map(k => k * D);
      const x = await pictures(a.file, times, pause), y = await pictures(b.file, times, pause);
      const sounds = [await loudness(a.file, [times[1], times[2], times[4]]), await loudness(b.file, [times[1], times[2], times[4]])];
      found = { blocks: x.map((f, i) => worstBlock(f, y[i], mirrored)), sound: envelopeGap(...sounds), detail: x.some(hasDetail) };
      sides[+mirrored] = found;
    } catch { return null; }
  }
  return found;
}
const hasDetail = f => { const m = f.reduce((s, v) => s + v, 0) / f.length; return f.reduce((s, v) => s + (v - m) ** 2, 0) / f.length > 9; };

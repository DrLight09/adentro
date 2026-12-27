/* Une los segmentos, de uno o varios archivos, en un MP4 nuevo (recomprime). Los originales no se tocan.
   La salida se arma en memoria. */
import { Output, BufferTarget, Mp4OutputFormat, CanvasSink, CanvasSource, AudioBufferSink, AudioBufferSource,
  getFirstEncodableVideoCodec, getFirstEncodableAudioCodec, QUALITY_VERY_HIGH } from 'mediabunny';
import { paint, outputSize, limitSize } from '../compose/paint.js';
import { lengthOf, speedOf, startOf } from '../timing/timeline.js';
import { toLayout, resample, span } from '../audio/mix.js';
import { openSource } from '../media/source.js';

/* si el teléfono no codifica el tamaño completo, se prueban lados largos menores */
async function videoFormat(full) {
  for (const long of [Infinity, 1920, 1280]) {
    const [width, height] = limitSize(full, long);
    const codec = await getFirstEncodableVideoCodec(['avc', 'vp9'], { width, height });
    if (codec) return { width, height, codec, reduced: width < full[0] };
  }
  throw new Error('Este dispositivo no puede codificar este video.');
}
/* un solo formato de audio para todo: el mejor de los archivos usados, hasta estéreo */
async function audioFormat(tracks) {
  if (!tracks.length) return null;
  const numberOfChannels = Math.min(2, Math.max(...tracks.map(t => t.numberOfChannels)));
  for (const sampleRate of [Math.max(...tracks.map(t => t.sampleRate)), 48000]) {
    const codec = await getFirstEncodableAudioCodec(['aac', 'opus'], { numberOfChannels, sampleRate });
    if (codec) return { numberOfChannels, sampleRate, codec };
  }
  throw new Error('Este dispositivo no puede codificar el audio.');
}

export async function renderClips(files, { clips, format }, { progress, signal, plan }) {
  const sources = new Map();
  let output;
  try {
    for (const id of new Set(clips.map(c => c.input))) sources.set(id, await openSource(id, files.get(id)));
    const deaf = clips.map(c => !c.mute && sources.get(c.input)).find(s => s && s.audio && !s.canHear);
    if (deaf) throw new Error(`No se puede leer el audio de «${deaf.file.name}». Silencia ese segmento para exportar.`);
    const v = await videoFormat(plan ? [plan.width, plan.height] : outputSize(clips, c => sources.get(c.input), format));
    const a = await audioFormat([...sources.values()].filter(s => s.canHear).map(s => s.audio));

    output = new Output({ format: new Mp4OutputFormat({ fastStart: 'in-memory' }), target: new BufferTarget() });
    const canvas = new OffscreenCanvas(v.width, v.height), g = canvas.getContext('2d');
    g.imageSmoothingQuality = 'high';
    const vsource = new CanvasSource(canvas, { codec: v.codec, bitrate: plan?.videoBitrate || QUALITY_VERY_HIGH });
    output.addVideoTrack(vsource);
    const asource = a && new AudioBufferSource({ codec: a.codec, bitrate: QUALITY_VERY_HIGH });
    if (asource) output.addAudioTrack(asource);
    await output.start();

    const total = startOf(clips, clips.length);
    let offset = 0;
    for (const c of clips) {
      const source = sources.get(c.input), from = source.zero + c.in, to = source.zero + c.out;
      const speed = speedOf(c), length = lengthOf(c);
      const pictures = async () => {
        for await (const f of new CanvasSink(source.video, { poolSize: 2 }).canvases(from, to)) {
          signal.throwIfAborted();
          const at = (f.timestamp - from) / speed;
          if (at < -1e-4 || at >= length - 1e-4) continue;
          paint(g, f.canvas, c, format);
          await vsource.add(offset + Math.max(0, at), Math.min(f.duration / speed, length - Math.max(0, at)));
          progress((offset + Math.max(0, at)) / total);
        }
      };
      /* cada segmento ocupa justo su duración, en trozos cortos; donde no haya audio, silencio */
      const sound = async () => {
        if (!asource) return;
        const rate = a.sampleRate, channels = a.numberOfChannels;
        const range = { start: Math.round(offset * rate), end: Math.round((offset + length) * rate) };
        range.written = range.start;
        const add = async (size, data) => {
          if (size <= 0) return;
          const out = new AudioBuffer({ numberOfChannels: channels, sampleRate: rate, length: size });
          data?.forEach((d, ch) => out.copyToChannel(d, ch));
          await asource.add(out);
          range.written += size;
        };
        const silence = async until => { while (range.written < until) await add(Math.min(rate, until - range.written)); };
        if (!c.mute && source.canHear) for await (const { buffer, timestamp } of new AudioBufferSink(source.audio).buffers(from, to)) {
          signal.throwIfAborted();
          const rel = timestamp - from, [first, last] = span(range, rel, buffer.duration, speed, rate);
          if (last <= first) continue;
          await silence(first);
          const data = Array.from({ length: buffer.numberOfChannels }, (_, ch) => buffer.getChannelData(ch));
          const position = ((first - range.start) / rate * speed - rel) * buffer.sampleRate;
          await add(last - first, toLayout(data, channels).map(d => resample(d, position, speed * buffer.sampleRate / rate, last - first)));
        }
        await silence(range.end);
      };
      await Promise.all([pictures(), sound()]);
      offset += length;
    }
    signal.throwIfAborted();
    await output.finalize();
    return { blob: new Blob([output.target.buffer], { type: 'video/mp4' }), width: v.width, height: v.height, reduced: v.reduced };
  } catch (e) {
    await output?.cancel().catch(() => {});
    throw e;
  } finally { sources.forEach(s => s.close()); }
}

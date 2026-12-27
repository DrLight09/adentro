/* Une los segmentos en un MP4 nuevo (recomprime). El original no se toca. La salida se arma en memoria. */
import { Input, BlobSource, Output, BufferTarget, Mp4OutputFormat, CanvasSink, CanvasSource,
  AudioBufferSink, AudioBufferSource, getFirstEncodableVideoCodec, getFirstEncodableAudioCodec,
  QUALITY_VERY_HIGH, MP4, QTFF, MATROSKA, WEBM, MPEG_TS, OGG } from 'mediabunny';
import { paint, frameSize } from '../compose/paint.js';

export async function renderClips(file, clips, progress) {
  const input = new Input({ source: new BlobSource(file), formats: [MP4, QTFF, MATROSKA, WEBM, MPEG_TS, OGG] });
  let output;
  try {
    const video = await input.getPrimaryVideoTrack(), audio = await input.getPrimaryAudioTrack();
    const zero = await video.getFirstTimestamp();
    const [width, height] = frameSize({ width: await video.getDisplayWidth(), height: await video.getDisplayHeight() }, clips[0]);
    const size = { width, height }, canvas = new OffscreenCanvas(width, height), g = canvas.getContext('2d');
    const vcodec = await getFirstEncodableVideoCodec(['avc', 'vp9'], size);
    if (!vcodec) throw new Error('Este dispositivo no puede codificar video a ese tamaño.');
    const acodec = audio && await getFirstEncodableAudioCodec(['aac', 'opus'],
      { numberOfChannels: audio.numberOfChannels, sampleRate: audio.sampleRate });
    if (audio && (!acodec || !await audio.canDecode())) throw new Error('No se puede conservar el audio de este video.');

    output = new Output({ format: new Mp4OutputFormat({ fastStart: 'in-memory' }), target: new BufferTarget() });
    const vsource = new CanvasSource(canvas, { codec: vcodec, bitrate: QUALITY_VERY_HIGH });
    output.addVideoTrack(vsource);
    const asource = audio && new AudioBufferSource({ codec: acodec, bitrate: QUALITY_VERY_HIGH });
    if (asource) output.addAudioTrack(asource);
    await output.start();

    const total = clips.reduce((s, c) => s + (c.out - c.in) / (c.speed || 1), 0);
    let offset = 0;
    for (const c of clips) {
      const from = zero + c.in, to = zero + c.out, speed = c.speed || 1, length = (c.out - c.in) / speed;
      const pictures = async () => {
        for await (const f of new CanvasSink(video, { poolSize: 2 }).canvases(from, to)) {
          const at = (f.timestamp - from) / speed;
          if (at < -1e-4 || at >= length - 1e-4) continue;
          paint(g, f.canvas, c);
          await vsource.add(offset + Math.max(0, at), Math.min(f.duration / speed, length - Math.max(0, at)));
          progress((offset + Math.max(0, at)) / total);
        }
      };
      /* el audio de cada segmento ocupa justo su duración; donde no haya, silencio */
      const sound = async () => {
        if (!asource) return;
        const rate = audio.sampleRate, out = new AudioBuffer({ numberOfChannels: audio.numberOfChannels, sampleRate: rate,
          length: Math.max(1, Math.round((offset + length) * rate) - Math.round(offset * rate)) });
        for await (const { buffer, timestamp } of c.mute ? [] : new AudioBufferSink(audio).buffers(from, to)) {
          /* a otra velocidad se toma la muestra del original que toca (cambia el tono) */
          const rel = timestamp - from, first = Math.max(0, Math.ceil(rel / speed * rate));
          const last = Math.min(out.length, Math.floor((rel + buffer.duration) / speed * rate));
          for (let ch = 0; ch < out.numberOfChannels; ch++) {
            const data = buffer.getChannelData(ch), dest = out.getChannelData(ch);
            for (let j = first; j < last; j++) dest[j] = data[Math.min(data.length - 1, Math.max(0, Math.round((j / rate * speed - rel) * rate)))];
          }
        }
        await asource.add(out);
      };
      await Promise.all([pictures(), sound()]);
      offset += length;
    }
    await output.finalize();
    return new Blob([output.target.buffer], { type: 'video/mp4' });
  } catch (e) {
    await output?.cancel().catch(() => {});
    throw e;
  } finally { input.dispose(); }
}

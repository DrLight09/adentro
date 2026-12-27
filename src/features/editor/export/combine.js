/* Video combinado: el completo de fondo y el recorte encima, en su sitio. Ninguna fuente se reduce.
   at = { x, y, w, h } en fracciones del completo. shift: instante del recorte = instante del completo + shift. */
import { Input, BlobSource, Output, BufferTarget, Mp4OutputFormat, CanvasSink, CanvasSource, AudioBufferSink,
  AudioBufferSource, getFirstEncodableVideoCodec, getFirstEncodableAudioCodec, QUALITY_VERY_HIGH, ALL_FORMATS } from 'mediabunny';

const even = n => 2 * Math.round(n / 2);
export const outputSize = (base, piece, at) => ({
  width: even(Math.max(base.width, piece.width / at.w)),
  height: even(Math.max(base.height, piece.height / at.h)),
});

export async function combine(baseFile, pieceFile, at, shift, progress) {
  const inputs = [baseFile, pieceFile].map(f => new Input({ source: new BlobSource(f), formats: ALL_FORMATS }));
  let output;
  try {
    const [base, piece] = await Promise.all(inputs.map(i => i.getPrimaryVideoTrack()));
    const [z0, z1] = await Promise.all([base, piece].map(t => t.getFirstTimestamp()));
    const measure = async t => ({ width: await t.getDisplayWidth(), height: await t.getDisplayHeight() });
    const size = outputSize(await measure(base), await measure(piece), at);
    const codec = await getFirstEncodableVideoCodec(['avc', 'vp9'], size);
    if (!codec) throw new Error(`Este dispositivo no puede codificar ${size.width} × ${size.height}.`);
    const audio = await inputs[0].getPrimaryAudioTrack();
    const acodec = audio && await getFirstEncodableAudioCodec(['aac', 'opus'],
      { numberOfChannels: audio.numberOfChannels, sampleRate: audio.sampleRate });
    if (audio && (!acodec || !await audio.canDecode())) throw new Error('No se puede conservar el audio.');

    output = new Output({ format: new Mp4OutputFormat({ fastStart: 'in-memory' }), target: new BufferTarget() });
    const canvas = new OffscreenCanvas(size.width, size.height), g = canvas.getContext('2d');
    g.imageSmoothingQuality = 'high';
    const video = new CanvasSource(canvas, { codec, bitrate: QUALITY_VERY_HIGH });
    output.addVideoTrack(video);
    const sound = audio && new AudioBufferSource({ codec: acodec, bitrate: QUALITY_VERY_HIGH });
    if (sound) output.addAudioTrack(sound);
    await output.start();

    const total = await base.computeDuration() - z0;
    const pictures = async () => {
      const top = new CanvasSink(piece, { poolSize: 2 });
      for await (const frame of new CanvasSink(base, { poolSize: 2 }).canvases()) {
        const t = frame.timestamp - z0;
        g.drawImage(frame.canvas, 0, 0, size.width, size.height);
        const over = t + shift >= 0 ? await top.getCanvas(z1 + t + shift) : null;
        /* pasado el final del recorte se deja solo el fondo */
        if (over && z1 + t + shift < over.timestamp + over.duration + 0.05)
          g.drawImage(over.canvas, at.x * size.width, at.y * size.height, at.w * size.width, at.h * size.height);
        await video.add(Math.max(0, t), frame.duration);
        progress(t / total);
      }
    };
    const copy = async () => {
      if (!sound) return;
      for await (const { buffer } of new AudioBufferSink(audio).buffers()) await sound.add(buffer);
    };
    await Promise.all([pictures(), copy()]);
    await output.finalize();
    return new Blob([output.target.buffer], { type: 'video/mp4' });
  } catch (e) {
    await output?.cancel().catch(() => {});
    throw e;
  } finally { inputs.forEach(i => i.dispose()); }
}

/* Une los segmentos en un MP4 nuevo (recomprime). El original no se toca. La salida se arma en memoria. */
import { Input, BlobSource, Output, BufferTarget, Mp4OutputFormat, VideoSampleSink, VideoSampleSource,
  AudioBufferSink, AudioBufferSource, getFirstEncodableVideoCodec, getFirstEncodableAudioCodec,
  QUALITY_VERY_HIGH, MP4, QTFF, MATROSKA, WEBM, MPEG_TS, OGG } from 'mediabunny';

export async function renderClips(file, clips, progress) {
  const input = new Input({ source: new BlobSource(file), formats: [MP4, QTFF, MATROSKA, WEBM, MPEG_TS, OGG] });
  let output;
  try {
    const video = await input.getPrimaryVideoTrack(), audio = await input.getPrimaryAudioTrack();
    const zero = await video.getFirstTimestamp();
    const vcodec = await getFirstEncodableVideoCodec(['avc', 'vp9'], { width: video.codedWidth, height: video.codedHeight });
    if (!vcodec) throw new Error('Este dispositivo no puede codificar video a ese tamaño.');
    const acodec = audio && await getFirstEncodableAudioCodec(['aac', 'opus'],
      { numberOfChannels: audio.numberOfChannels, sampleRate: audio.sampleRate });
    if (audio && (!acodec || !await audio.canDecode())) throw new Error('No se puede conservar el audio de este video.');

    output = new Output({ format: new Mp4OutputFormat({ fastStart: 'in-memory' }), target: new BufferTarget() });
    const vsource = new VideoSampleSource({ codec: vcodec, bitrate: QUALITY_VERY_HIGH });
    output.addVideoTrack(vsource, { rotation: await video.getRotation() });
    const asource = audio && new AudioBufferSource({ codec: acodec, bitrate: QUALITY_VERY_HIGH });
    if (asource) output.addAudioTrack(asource);
    await output.start();

    const total = clips.reduce((s, c) => s + c.out - c.in, 0);
    let offset = 0;
    for (const c of clips) {
      const from = zero + c.in, to = zero + c.out, length = c.out - c.in;
      const pictures = async () => {
        for await (const s of new VideoSampleSink(video).samples(from, to)) {
          try {
            const at = s.timestamp - from;
            if (at < -1e-4 || at >= length - 1e-4) continue;
            const end = Math.min(length, at + s.duration);
            s.setTimestamp(offset + Math.max(0, at));
            if (end > at) s.setDuration(end - at);
            await vsource.add(s);
            progress((offset + Math.max(0, at)) / total);
          } finally { s.close(); }
        }
      };
      /* el audio de cada segmento ocupa justo su duración; donde no haya, silencio */
      const sound = async () => {
        if (!asource) return;
        const rate = audio.sampleRate, out = new AudioBuffer({ numberOfChannels: audio.numberOfChannels, sampleRate: rate,
          length: Math.max(1, Math.round((offset + length) * rate) - Math.round(offset * rate)) });
        for await (const { buffer, timestamp } of new AudioBufferSink(audio).buffers(from, to)) {
          const at = Math.round((timestamp - from) * rate);
          for (let ch = 0; ch < out.numberOfChannels; ch++) {
            const data = buffer.getChannelData(ch).subarray(Math.max(0, -at), Math.max(0, out.length - at));
            if (data.length) out.copyToChannel(data, ch, Math.max(0, at));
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

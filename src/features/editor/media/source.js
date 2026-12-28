/* Un archivo del proyecto, abierto una sola vez: pistas, medidas, límites de cuadro y miniaturas. */
import { Input, BlobSource, CanvasSink, ALL_FORMATS } from 'mediabunny';
import { frameTimes } from '../../visor/analysis/tracks.js';
import { repairTrack } from './level.js';
import { boundsOf } from '../timing/frames.js';

export async function openSource(id, file) {
  const input = new Input({ source: new BlobSource(file), formats: ALL_FORMATS });
  try {
    const video = await input.getPrimaryVideoTrack(), audio = await input.getPrimaryAudioTrack();
    repairTrack(video);
    if (!video) throw new Error('el archivo no tiene pista de video');
    if (!await video.canDecode()) throw new Error(`este teléfono no deja decodificar su video (${String(video.codec || 'códec desconocido').toUpperCase()})`);
    const zero = await video.getFirstTimestamp();
    /* se abre con cuadros estimados; los exactos (hay que recorrer el archivo) llegan después. El final no cambia. */
    const duration = await input.computeDuration() - zero;
    const fps = (await video.computePacketStats(90)).averagePacketRate || 30;
    const bounds = boundsOf(Array.from({ length: Math.max(2, Math.floor(duration * fps)) }, (_, i) => i / fps), duration);
    const source = { id, file, video, audio, canHear: !!audio && await audio.canDecode(), zero, bounds, end: bounds.at(-1),
      width: await video.getDisplayWidth(), height: await video.getDisplayHeight(), thumbs: [],
      step: Math.max(1, bounds.at(-1) / 120), close: () => input.dispose() };
    frameTimes(file).then(times => { if (times) source.bounds = boundsOf(times, duration); });
    return source;
  } catch (e) { input.dispose(); throw e; }
}

/* miniaturas de la tira: en una sola pasada del video, y esperan mientras se reproduce */
export async function loadThumbs(source, alive, ready, busy = () => false) {
  const { thumbs, step, end, zero } = source, sink = new CanvasSink(source.video, { height: 104 });
  const times = [];
  for (let k = 0; k * step < end; k++) times.push(zero + Math.min(end - 0.05, (k + 0.5) * step));
  let k = 0;
  for await (const shot of sink.canvasesAtTimestamps(times)) {
    while (busy() && alive()) await new Promise(ok => setTimeout(ok, 250));
    if (!alive()) return;
    if (shot) thumbs[k] = shot.canvas.toDataURL('image/jpeg', 0.6);
    if (++k % 4 === 0 || k === times.length) ready();
  }
}

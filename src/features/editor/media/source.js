/* Un archivo del proyecto, abierto una sola vez: pistas, medidas, límites de cuadro y miniaturas. */
import { Input, BlobSource, CanvasSink, ALL_FORMATS } from 'mediabunny';
import { frameTimes } from '../../visor/analysis/tracks.js';
import { boundsOf } from '../timing/frames.js';

export async function openSource(id, file) {
  const input = new Input({ source: new BlobSource(file), formats: ALL_FORMATS });
  try {
    const video = await input.getPrimaryVideoTrack(), audio = await input.getPrimaryAudioTrack();
    const times = await frameTimes(file);
    if (!video || !times || !await video.canDecode()) throw new Error('video no decodificable');
    const zero = await video.getFirstTimestamp();
    const bounds = boundsOf(times, await input.computeDuration() - zero);
    return { id, file, video, audio, canHear: !!audio && await audio.canDecode(), zero, bounds, end: bounds.at(-1),
      width: await video.getDisplayWidth(), height: await video.getDisplayHeight(), thumbs: [],
      step: Math.max(1, bounds.at(-1) / 120), close: () => input.dispose() };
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

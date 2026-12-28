/* Informe de por qué un video no abre: prueba cada paso por separado y sigue aunque uno falle. */
import { Input, BlobSource, ALL_FORMATS, CanvasSink } from 'mediabunny';

const limit = (p, ms = 15000) => Promise.race([p, new Promise((_, no) => setTimeout(() => no(new Error('sin respuesta')), ms))]);

/* lo que hacía el editor antes: el reproductor del sistema */
function player(file) {
  const v = document.createElement('video'), url = URL.createObjectURL(file);
  v.muted = true; v.preload = 'auto';
  return limit(new Promise((ok, no) => {
    v.onloadeddata = () => ok(`abre, ${v.videoWidth}×${v.videoHeight}`);
    v.onerror = () => no(new Error(`error ${v.error?.code}: ${v.error?.message || ''}`));
    v.src = url;
  })).finally(() => { v.removeAttribute('src'); v.load(); URL.revokeObjectURL(url); });
}

export async function diagnose(file) {
  const lines = [`Archivo: ${file.name}`, `Tamaño: ${file.size} bytes · tipo: ${file.type || 'sin tipo'}`, `Sistema: ${navigator.userAgent}`];
  const step = async (name, run) => {
    try { const r = await limit(Promise.resolve().then(run)); lines.push(`OK ${name}: ${r}`); return r; }
    catch (e) { lines.push(`FALLA ${name}: ${e?.name || ''} ${e?.message || e}`); return null; }
  };
  await step('leer inicio', async () => (await file.slice(0, 65536).arrayBuffer()).byteLength);
  await step('leer final', async () => (await file.slice(-65536).arrayBuffer()).byteLength);
  await step('reproductor del sistema', () => player(file));
  const input = new Input({ source: new BlobSource(file), formats: ALL_FORMATS });
  try {
    await step('formato', async () => (await input.getFormat()).name);
    let video = null;
    await step('pista de video', async () => { video = await input.getPrimaryVideoTrack(); if (!video) throw new Error('no hay'); return video.codec || 'códec desconocido'; });
    if (video) {
      await step('códec exacto', () => video.getCodecParameterString());
      await step('medidas', async () => `${await video.getDisplayWidth()}×${await video.getDisplayHeight()}`);
      await step('color', async () => JSON.stringify(await video.getColorSpace()));
      await step('WebCodecs lo admite', async () => String(await video.canDecode()));
      await step('duración', () => input.computeDuration());
      await step('cuadros por segundo', async () => (await video.computePacketStats(90)).averagePacketRate);
      await step('decodificar un cuadro', async () => {
        const shot = await new CanvasSink(video, { height: 104 }).getCanvas(await video.getFirstTimestamp());
        if (!shot) throw new Error('no salió ningún cuadro');
        return 'sí';
      });
    }
    await step('audio', async () => { const a = await input.getPrimaryAudioTrack(); return a ? `${a.codec}, se puede decodificar: ${await a.canDecode()}` : 'sin audio'; });
  } finally { input.dispose(); }
  return lines.join('\n');
}

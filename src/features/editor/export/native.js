/* En el APK exporta ExportService (nativo). Aquí solo se le entregan los archivos y se sigue su avance. */
import { outputSize } from '../compose/paint.js';

const CHUNK = 1 << 20;
const base64 = blob => new Promise((ok, no) => {
  const r = new FileReader();
  r.onload = () => ok(r.result.slice(r.result.indexOf(',') + 1)); r.onerror = () => no(r.error);
  r.readAsDataURL(blob);
});

export async function renderNative(sources, { clips, format }, name, { signal, progress, phase }) {
  const { Filesystem: fs, Adentro: native } = window.Capacitor.Plugins, directory = 'CACHE', uris = new Map();
  if ((await native.exportStatus()).state === 'running') throw new Error('Ya hay un video exportándose.');
  await fs.rmdir({ path: 'export', directory, recursive: true }).catch(() => {});
  /* la página no conoce la ruta real de un archivo: se copia por partes para que el servicio pueda leerlo */
  const used = [...new Set(clips.map(c => c.input))], total = used.reduce((s, id) => s + sources.get(id).file.size, 0);
  let copied = 0;
  for (const [n, id] of used.entries()) {
    const { file } = sources.get(id), path = 'export/fuente' + n;
    /* elegido con el selector del teléfono: el servicio lo lee de donde está, sin copiar */
    const found = await native.locate({ name: file.name, size: file.size });
    if (found.uri) { uris.set(id, found.uri); copied += file.size; continue; }
    for (let at = 0; !at || at < file.size; at += CHUNK) {
      if (signal.aborted) throw new Error('cancelada');
      await fs[at ? 'appendFile' : 'writeFile']({ path, directory, recursive: true, data: await base64(file.slice(at, at + CHUNK)) });
      copied += Math.min(CHUNK, file.size - at);
      phase('Preparando los videos'); progress(copied / total);
    }
    uris.set(id, (await fs.getUri({ path, directory })).uri);
  }
  const [width, height] = outputSize(clips, c => sources.get(c.input), format), folder = window.AdentroSave.folder();
  if (signal.aborted) throw new Error('cancelada');
  await native.exportStart({ job: JSON.stringify({ name, width, height, fill: !!format.fill, tree: folder?.uri || '', folder: folder?.name || '',
    clips: clips.map(c => ({ uri: uris.get(c.input), in: c.in, out: c.out, speed: c.speed || 1, mute: !!c.mute, turn: c.turn || 0, flip: !!c.flip })) }) });
  const cancel = () => native.exportCancel();
  signal.addEventListener('abort', cancel);
  try {
    for (;;) {
      await new Promise(ok => setTimeout(ok, 500));
      if (signal.aborted) throw new Error('cancelada');
      const s = await native.exportStatus();
      phase('Exportando tu video', true); progress(s.progress / 100);
      if (s.state === 'error') throw new Error(s.error);
      if (s.state === 'done') return { where: s.where, width: s.width, height: s.height, size: s.size, url: window.Capacitor.convertFileSrc(s.output) };
    }
  } finally { signal.removeEventListener('abort', cancel); }
}

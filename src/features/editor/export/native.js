/* En el APK exporta ExportService (nativo). Aquí solo se le entregan los archivos y se sigue su avance. */
import { exportPlan } from './quality.js';

const CHUNK = 1 << 20;
const base64 = blob => new Promise((ok, no) => {
  const r = new FileReader();
  r.onload = () => ok(r.result.slice(r.result.indexOf(',') + 1)); r.onerror = () => no(r.error);
  r.readAsDataURL(blob);
});

const plugins = () => window.Capacitor.Plugins;

async function prepare() {
  const { Filesystem: fs, Adentro: native } = plugins();
  if ((await native.exportStatus()).state === 'running') throw new Error('Ya hay un video exportándose.');
  await fs.rmdir({ path: 'export', directory: 'CACHE', recursive: true }).catch(() => {});
}

/* origen del archivo para el servicio: el del selector si se conoce; si no, una copia por partes en la caché */
async function sourceUri(file, n, signal, copied) {
  const { Filesystem: fs, Adentro: native } = plugins(), directory = 'CACHE', path = 'export/fuente' + n;
  const found = await native.locate({ name: file.name, size: file.size });
  if (found.uri) { copied(file.size); return found.uri; }
  for (let at = 0; !at || at < file.size; at += CHUNK) {
    if (signal.aborted) throw new Error('cancelada');
    await fs[at ? 'appendFile' : 'writeFile']({ path, directory, recursive: true, data: await base64(file.slice(at, at + CHUNK)) });
    copied(Math.min(CHUNK, file.size - at));
  }
  return (await fs.getUri({ path, directory })).uri;
}

/* arranca el servicio y sigue su avance hasta que termine */
async function follow(job, { signal, progress, phase }) {
  const { Adentro: native } = plugins(), folder = window.AdentroSave.folder();
  if (signal.aborted) throw new Error('cancelada');
  await native.exportStart({ job: JSON.stringify({ ...job, tree: folder?.uri || '', folder: folder?.name || '' }) });
  const cancel = () => native.exportCancel();
  signal.addEventListener('abort', cancel);
  try {
    for (;;) {
      await new Promise(ok => setTimeout(ok, 500));
      if (signal.aborted) throw new Error('cancelada');
      const s = await native.exportStatus();
      phase('Exportando tu video', true); progress(s.progress / 100);
      if (s.state === 'error') throw new Error(s.error);
      if (s.state === 'idle') throw new Error('cancelada');
      if (s.state === 'done') return { where: s.where, width: s.width, height: s.height, size: s.size, url: window.Capacitor.convertFileSrc(s.output) };
    }
  } finally { signal.removeEventListener('abort', cancel); }
}

export async function renderNative(sources, { clips, format }, name, { parts, ...options }) {
  await prepare();
  const uris = new Map(), used = [...new Set(clips.map(c => c.input))];
  const total = used.reduce((sum, id) => sum + sources.get(id).file.size, 0);
  let done = 0;
  for (const [n, id] of used.entries())
    uris.set(id, await sourceUri(sources.get(id).file, n, options.signal, bytes => {
      done += bytes; options.phase('Preparando los videos'); options.progress(done / total);
    }));
  const job = part => {
    const { width, height, videoBitrate } = exportPlan(sources, part, options.quality);
    return { name: part.name, width, height, videoBitrate, fill: !!part.format.fill,
      clips: part.clips.map(c => ({ uri: uris.get(c.input), in: c.in, out: c.out, speed: c.speed || 1, mute: !!c.mute, turn: c.turn || 0, flip: !!c.flip, crop: c.crop || null })) };
  };
  if (!parts) return follow(job({ name, clips, format }), options);
  const made = await follow({ parts: parts.map(job) }, options);
  return { ...made, url: '', count: parts.length };
}

/* Comprimir y convertir: un archivo entero con el codificador del teléfono. Los módulos clásicos lo llaman
   desde window; sin APK no existe y siguen con FFmpeg. */
async function transcode(file, { name, width = 0, height = 0, videoBitrate = 0, mute = false }, options) {
  await prepare();
  let done = 0;
  const uri = await sourceUri(file, 0, options.signal, bytes => { done += bytes; options.phase('Preparando el video'); options.progress(done / file.size); });
  return follow({ name, width, height, videoBitrate, whole: true, clips: [{ uri, mute }] }, options);
}
if (window.Capacitor?.isNativePlatform?.()) window.AdentroVideo = {
  /* con avance y «Cancelar» dentro de la pantalla que lo pide; devuelve false si se canceló */
  async run(file, settings, { say, btns, out }) {
    const stop = new AbortController(), before = [...btns.childNodes];
    const button = (text, onclick) => Object.assign(document.createElement('button'), { type: 'button', className: 'btn', textContent: text, onclick });
    let title = 'Preparando el video';
    btns.replaceChildren(button('Cancelar', () => stop.abort())); out.replaceChildren();
    try {
      const made = await transcode(file, settings, { signal: stop.signal, phase: text => { title = text; },
        progress: p => say(title + '… ' + Math.round(p * 100) + ' %', p) });
      say(`Guardado en ${made.where} · ${(made.size / 2 ** 20).toFixed(1)} MB (antes ${(file.size / 2 ** 20).toFixed(1)} MB).`, null, 'alert ok');
      out.replaceChildren(button('Compartir', () => plugins().Adentro.shareExport({ name: settings.name })));
      return true;
    } catch (e) {
      if (!stop.signal.aborted) throw e;
      say('Cancelado.', null); return false;
    } finally { btns.replaceChildren(...before); }
  },
};

/* Borradores del editor: montaje, historial, posición y de dónde salen los videos.
   En el APK se guarda la ubicación; sin ella, una copia (solo hasta 100 MB). */
const LIMIT = 100 * 1024 * 1024;
let db;
const open = () => db ||= new Promise((ok, no) => {
  const r = indexedDB.open('adentro-borradores', 1);
  r.onupgradeneeded = () => { r.result.createObjectStore('d', { keyPath: 'id' }); r.result.createObjectStore('f'); };
  r.onsuccess = () => ok(r.result); r.onerror = () => { db = null; no(r.error); };
});
const tx = async (store, mode, fn) => {
  const t = (await open()).transaction(store, mode), r = fn(t.objectStore(store));
  return new Promise((ok, no) => { t.oncomplete = () => ok(r.result); t.onabort = () => no(t.error); });
};
const fileKey = r => `${r.name}|${r.size}|${r.mtime}`;
export const list = async () => (await tx('d', 'readonly', s => s.getAll())).sort((a, b) => b.updated - a.updated);
export const put = d => tx('d', 'readwrite', s => s.put(d));
export async function remember(ref, file) {
  const at = window.Visor.phone?.ref(file);
  if (at) return { ...ref, native: { ...at, name: file.name, size: file.size } };
  if (file.size <= LIMIT && !await tx('f', 'readonly', s => s.count(fileKey(ref))))
    await tx('f', 'readwrite', s => s.put(file, fileKey(ref)));
  return ref;
}
/* los videos que todavía se pueden abrir; los que falten los pide el editor */
export async function filesOf(draft) {
  const far = draft.sources.filter(r => r.native);
  const got = far.length && window.Visor.phone
    ? await window.Visor.phone.restore(far.map(r => r.native)).catch(() => new Map()) : new Map();
  const files = await Promise.all(draft.sources.map(async r => got.get(r.native?.uri) || tx('f', 'readonly', s => s.get(fileKey(r)))));
  return files.filter(Boolean);
}
export async function remove(id) {
  await tx('d', 'readwrite', s => s.delete(id));
  const used = new Set((await list()).flatMap(d => d.sources.map(fileKey)));
  for (const k of await tx('f', 'readonly', s => s.getAllKeys())) if (!used.has(k)) await tx('f', 'readwrite', s => s.delete(k));
}

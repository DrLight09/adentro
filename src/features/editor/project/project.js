/* El proyecto: de qué archivos lee, el formato de salida y los segmentos. Sin DOM, para probarlo con Node.
   Estado en memoria (lo que entra en deshacer): { format: { ratio, fill }, clips }. */
export const FORMAT = Object.freeze({ ratio: 0, fill: false });
export const refOf = (id, f) => ({ id, name: f.name, size: f.size, mtime: f.lastModified });
export const newSourceId = ids => 's' + (1 + [...ids].reduce((m, id) => Math.max(m, +id.slice(1) || 0), 0));

/* El mismo video en otra elección de archivos. Android puede cambiar el nombre o la fecha según el selector,
   así que basta con que coincidan dos de los tres datos, siempre con el tamaño. */
export function findFile(ref, files) {
  const same = files.filter(f => f.size === ref.size);
  return same.find(f => f.name === ref.name && f.lastModified === ref.mtime)
    || same.find(f => f.name === ref.name) || same.find(f => f.lastModified === ref.mtime) || null;
}

/* Un video por bloque: cada uno conserva su propia proporción (ya girado y recortado), sin bordes negros.
   fill cubre el píxel que puede sobrar al redondear a medidas pares. */
export const apart = (clips, name) => clips.map((clip, i) => ({
  name: name.replace(/\.[^.]+$/, '') + `-bloque-${i + 1}.mp4`, clips: [clip], format: { ratio: 0, fill: true },
}));

/* solo se guardan las fuentes que algún segmento usa */
export function save(state, refs) {
  const used = new Set(state.clips.map(c => c.input));
  return { v: 2, sources: refs.filter(r => used.has(r.id)), format: state.format, clips: state.clips };
}

/* Lee lo guardado. La versión 1 era solo la lista de segmentos de un archivo, con el formato repetido en cada uno.
   null = no hay nada utilizable. */
export function load(raw, first) {
  const old = Array.isArray(raw);
  if (!raw || !(old || raw.v === 2)) return null;
  const clips = old ? raw.map(({ ratio, fill, ...c }) => ({ ...c, input: 's1' })) : raw.clips;
  const sources = old ? [refOf('s1', first)] : raw.sources;
  const format = old ? { ratio: raw[0]?.ratio || 0, fill: !!raw[0]?.fill } : { ...FORMAT, ...raw.format };
  const ok = Array.isArray(clips) && clips.length && Array.isArray(sources)
    && clips.every(c => c.in >= 0 && c.out > c.in && sources.some(s => s.id === c.input));
  return ok ? { sources, format, clips } : null;
}
/* el montaje sin las fuentes que no se encontraron; null si no queda ningún segmento */
export function without(saved, ids) {
  const clips = saved.clips.filter(c => !ids.includes(c.input));
  return clips.length ? { ...saved, clips, sources: saved.sources.filter(s => !ids.includes(s.id)) } : null;
}

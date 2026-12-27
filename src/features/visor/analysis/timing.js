/* Cuánto tarda cada fase del análisis en este teléfono: con esto se decide qué vale la pena pasar a nativo. */
const KEY = 'adentro.tiempos';
const read = () => { try { return JSON.parse(localStorage.getItem(KEY)) || {}; } catch { return {}; } };

export async function timed(phase, work) {
  const from = performance.now();
  try { return await work; }
  finally {
    const all = read(), [ms, times] = all[phase] || [0, 0];
    all[phase] = [ms + performance.now() - from, times + 1];
    try { localStorage.setItem(KEY, JSON.stringify(all)); } catch { /* sin espacio: no se mide */ }
  }
}
export const timings = () => Object.entries(read())
  .map(([phase, [ms, times]]) => `${phase}: ${(ms / 1000).toFixed(1)} s en ${times} (${(ms / 1000 / times).toFixed(2)} s cada uno)`).join('\n');

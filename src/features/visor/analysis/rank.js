/* Cuál conservar dentro de un grupo de duplicados, y por qué. */
export const dataRate = it => it.video ? (it.duration ? it.file.size / it.duration : 0) : it.file.size / Math.max(1, it.w * it.h);

const byRate = (a, b) => { const x = dataRate(a), y = dataRate(b); return Math.abs(x - y) <= .02 * Math.max(x, y) ? 0 : y - x; };
const byAge = (a, b) => { const d = a.file.lastModified - b.file.lastModified; return Math.abs(d) <= 60000 ? 0 : d; };

/* primero el más completo: perder contenido pesa más que perder calidad. 1 s de margen por redondeos */
const byLength = (a, b) => { const d = (b.duration || 0) - (a.duration || 0); return Math.abs(d) <= 1 ? 0 : d; };

export const quality = (a, b) =>
  byLength(a, b) || b.w * b.h - a.w * a.h || byRate(a, b) || b.file.size - a.file.size || byAge(a, b) || a.file.name.localeCompare(b.file.name);
export const best = group => group.slice().sort(quality)[0];

export function why(group, pick) {
  const others = group.filter(x => x !== pick);
  if (others.some(x => byLength(pick, x) < 0)) return 'es el más largo';
  if (others.some(x => x.w * x.h !== pick.w * pick.h)) return 'mayor resolución';
  if (others.some(x => byRate(pick, x) !== 0)) return 'más datos por segundo';
  if (others.some(x => x.file.size !== pick.file.size)) return 'más pesado';
  if (others.some(x => byAge(pick, x) < 0)) return 'más antiguo';
  return 'son prácticamente idénticos';
}

/* De lo que se va a quitar, lo que dura más que todo lo que se conserva de su grupo. */
export function lostContent(groups, removing) {
  const worst = new Map();
  for (const { g } of groups) {
    const kept = g.filter(i => !removing.has(i));
    if (!kept.length) continue;
    const longest = Math.max(...kept.map(i => i.duration || 0));
    for (const item of g) {
      const extra = (item.duration || 0) - longest;
      if (removing.has(item) && extra > 1 && !(worst.get(item) >= extra)) worst.set(item, extra);
    }
  }
  return [...worst].map(([item, extra]) => ({ item, extra }));
}

export function lengthWarning(lost, time) {
  if (!lost.length) return '';
  const names = lost.slice(0, 5).map(x => `• ${x.item.file.name}: dura ${time(x.extra)} más que lo que conservas`).join('\n');
  return `⚠ Ojo: puedes perder contenido. Aunque se vea peor, lo más largo puede tener partes que lo demás no tiene.\n${names}${lost.length > 5 ? `\n…y ${lost.length - 5} más` : ''}\n\n`;
}

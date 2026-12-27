/* Informe de un grupo: con qué medidas se juntó cada archivo con el primero. Sirve para ajustar los límites
   con casos reales (falsos positivos y los que no se detectan). */
import * as fmt from '../../../shared/format.js';
import { matchPair, align, LEVELS } from './match.js';
import { ncc, colorDistance, flip } from './signature.js';
import { measure } from './fine.js';

const n = (v, d = 3) => Number.isFinite(v) ? v.toFixed(d) : '—';
const about = (it, tag) => `${tag}: ${it.file.name} | ${it.w}×${it.h} | ${n(it.duration, 2)} s | ${fmt.size(it.file.size)}`;

export async function groupReport(group, level, pause) {
  const [a, ...rest] = group.g, out = [`Informe de duplicados | exigencia: ${level} | ${group.trimmed ? 'con distinta duración' : 'misma duración'}`, about(a, 'A')];
  for (const [k, b] of rest.entries()) {
    const hit = matchPair(a, b, LEVELS[level]), mirrored = !!hit?.mirrored || group.mirrored.has(b);
    const pairs = align(a, b)[0].pairs.map(([x, y]) => { const z = mirrored ? flip(y) : y; return [ncc(x, z), colorDistance(x, z)]; });
    out.push('', about(b, `B${k + 1}`),
      `Decidió: ${!hit ? 'segunda revisión o copia idéntica' : hit.still ? 'prueba fina' : 'firma, ' + hit.kind}${mirrored ? ' (volteado)' : ''}`,
      `Firma: ${pairs.length} cuadros | mínimo ${n(Math.min(...pairs.map(p => p[0])))} | media ${n(pairs.reduce((s, p) => s + p[0], 0) / pairs.length)} | color máx ${n(Math.max(...pairs.map(p => p[1])), 1)}`);
    if (!a.video || !b.video) continue;
    const m = await measure(a, b, { mirrored, pause });
    out.push(m ? `Imagen por zonas: ${m.blocks.map(x => n(x, 1)).join(' / ')} | Sonido: ${n(m.sound)} | Con detalle: ${m.detail ? 'sí' : 'no'}` : 'Prueba fina: no se pudo leer');
  }
  return out.join('\n');
}

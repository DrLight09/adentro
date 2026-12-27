/* Resolución y calidad elegidas al exportar. Recodificar nunca es sin pérdida: «igual» usa el bitrate del original. */
import { outputSize, limitSize } from '../compose/paint.js';

export const SIDES = [['Original', 0], ['1080p', 1080], ['720p', 720], ['480p', 480]];
export const LEVELS = [['Igual al original', 1], ['Equilibrada', .6], ['Liviana', .35]];
const AUDIO = 128e3;

export function exportPlan(sources, { clips, format }, { side = 0, level = 1 } = {}) {
  const full = outputSize(clips, c => sources.get(c.input), format), short = Math.min(...full);
  const [width, height] = side && side < short ? limitSize(full, Math.max(...full) * side / short) : full;
  const used = [...new Set(clips.map(c => c.input))].map(id => sources.get(id));
  const original = Math.max(...used.map(s => s.file.size * 8 / s.end - AUDIO), 500e3);
  const videoBitrate = Math.round(Math.max(400e3, original * level * (width * height / (full[0] * full[1])) ** .75));
  const seconds = clips.reduce((t, c) => t + (c.out - c.in) / (c.speed || 1), 0);
  return { width, height, videoBitrate, bytes: (videoBitrate + AUDIO) * seconds / 8 };
}

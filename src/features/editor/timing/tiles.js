/* Casillas de la tira, como en InShot: ancho fijo en pantalla; el zoom cambia cuánto tiempo cubre cada una.
   Devuelve solo las que caen entre `from` y `to` (píxeles dentro del bloque). at = segundos de resultado al centro. */
export const TILE = 52;
export function visibleTiles(width, from, to, pps) {
  const out = [], end = Math.min(width, to);
  for (let k = Math.max(0, Math.floor(from / TILE)); k * TILE < end; k++)
    out.push({ k, x: k * TILE, at: Math.min(width, (k + .5) * TILE) / pps });
  return out;
}

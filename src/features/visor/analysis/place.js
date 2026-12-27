/* ¿Es «piece» un pedazo de «full»? Ambos en gris: { d, w, h }. Devuelve su lugar en fracciones de «full». */
function score(full, piece, r, n) {
  let a = 0, b = 0, aa = 0, bb = 0, ab = 0;
  for (let j = 0; j < n; j++) for (let i = 0; i < n; i++) {
    const u = (i + .5) / n, v = (j + .5) / n;
    const x = piece.d[(v * piece.h | 0) * piece.w + (u * piece.w | 0)];
    const y = full.d[Math.min(full.h - 1, (r.y + v * r.h) * full.h | 0) * full.w + Math.min(full.w - 1, (r.x + u * r.w) * full.w | 0)];
    a += x; b += y; aa += x * x; bb += y * y; ab += x * y;
  }
  const c = n * n, den = Math.sqrt((aa - a * a / c) * (bb - b * b / c));
  return den ? (ab - a * b / c) / den : 0;
}
export function findPlace(full, piece) {
  const shape = (piece.h / piece.w) * (full.w / full.h);   // alto/ancho en fracciones
  let best = { score: -1 };
  const tryAt = (r, n) => {
    if (r.x < 0 || r.y < 0 || r.x + r.w > 1.001 || r.y + r.h > 1.001 || r.w < .2 || r.h < .2) return;
    const s = score(full, piece, r, n);
    if (s > best.score) best = { ...r, score: s };
  };
  for (let w = .3; w <= 1.0001; w += .025) {
    const h = w * shape;
    if (h > 1.001) break;
    for (let y = 0; y <= 1.001 - h; y += 2 / full.h) for (let x = 0; x <= 1.001 - w; x += 2 / full.w) tryAt({ x, y, w, h }, 16);
  }
  if (best.score < .5) return null;
  /* afinar cada lado por separado (también corrige estirados) */
  best.score = score(full, piece, best, 48);
  for (let step = .02; step > .002; step /= 2) for (let again = true, i = 0; again && i < 20; i++) {
    const before = best.score;
    for (const k of ['x', 'y', 'w', 'h']) for (const d of [-step, step]) tryAt({ x: best.x, y: best.y, w: best.w, h: best.h, [k]: best[k] + d }, 48);
    again = best.score > before;
  }
  return best;
}

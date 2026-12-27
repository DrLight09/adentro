/* Recorte en fracciones { x, y, w, h } del cuadro ya girado y volteado. W y H = sus píxeles. */
export const RATIOS = [['Libre', 0], ['Original', -1], ['1:1', 1], ['4:5', 4 / 5], ['9:16', 9 / 16], ['16:9', 16 / 9], ['3:4', 3 / 4],
  ['2:3', 2 / 3], ['3:2', 3 / 2], ['2.35:1', 2.35], ['2:1', 2], ['1:2', 1 / 2]];
export const FULL = { x: 0, y: 0, w: 1, h: 1 };
const clamp = (v, a, b) => Math.min(b, Math.max(a, v));
const MIN = .05;

/* el mayor recorte centrado con esa proporción de píxeles (-1 = la del video) */
export function fit(ratio, W, H) {
  const r = ratio < 0 ? W / H : ratio, w = Math.min(1, r * H / W), h = w * W / H / r;
  return { x: (1 - w) / 2, y: (1 - h) / 2, w, h };
}
/* handle: 'move' o los bordes que se arrastran ('n', 'se', 'w'…). Con proporción fija se conserva. */
export function drag(from, handle, dx, dy, ratio, W, H) {
  if (handle === 'move') return { ...from, x: clamp(from.x + dx, 0, 1 - from.w), y: clamp(from.y + dy, 0, 1 - from.h) };
  const west = handle.includes('w'), north = handle.includes('n'), horizontal = west || handle.includes('e'), vertical = north || handle.includes('s');
  /* el lado opuesto queda fijo */
  const ax = west ? from.x + from.w : from.x, ay = north ? from.y + from.h : from.y;
  const maxW = west ? ax : 1 - ax, maxH = north ? ay : 1 - ay;
  let w = horizontal ? clamp(from.w + (west ? -dx : dx), MIN, maxW) : from.w;
  let h = vertical ? clamp(from.h + (north ? -dy : dy), MIN, maxH) : from.h;
  if (ratio) {
    const k = (ratio < 0 ? W / H : ratio) * H / W;   // w = h·k
    if (!horizontal) w = h * k;
    w = Math.min(w, maxW, maxH * k); h = w / k;
  }
  return { x: west ? ax - w : Math.min(ax, 1 - w), y: north ? ay - h : Math.min(ay, 1 - h), w, h };
}
/* ancho y alto escritos a mano, en píxeles, sin mover el centro más de lo necesario */
export function resize(from, width, height, W, H) {
  const w = clamp((width || from.w * W) / W, MIN, 1), h = clamp((height || from.h * H) / H, MIN, 1);
  return { x: clamp(from.x + (from.w - w) / 2, 0, 1 - w), y: clamp(from.y + (from.h - h) / 2, 0, 1 - h), w, h };
}

/* Zona con imagen de un cuadro RGBA: quita desde cada orilla las filas y columnas casi totalmente negras
   (se tolera un 1,5 % de puntos claros por el ruido de la compresión). null = todo el cuadro es negro. */
export function contentBox(rgba, W, H) {
  const lit = i => rgba[i] > 28 || rgba[i + 1] > 28 || rgba[i + 2] > 28;
  const row = y => { let n = 0; for (let x = 0; x < W; x++) n += lit((y * W + x) * 4); return n > W * .015; };
  const column = x => { let n = 0; for (let y = 0; y < H; y++) n += lit((y * W + x) * 4); return n > H * .015; };
  let top = 0, bottom = H - 1, left = 0, right = W - 1;
  while (top < H && !row(top)) top++;
  if (top === H) return null;
  while (!row(bottom)) bottom--;
  while (left < right && !column(left)) left++;
  while (right > left && !column(right)) right--;
  return { x: left / W, y: top / H, w: (right - left + 1) / W, h: (bottom - top + 1) / H };
}
/* junta lo visto en varios cuadros: solo es borde lo que es negro en todos */
export function union(boxes) {
  const seen = boxes.filter(Boolean);
  if (!seen.length) return null;
  const x = Math.min(...seen.map(b => b.x)), y = Math.min(...seen.map(b => b.y));
  return { x, y, w: Math.max(...seen.map(b => b.x + b.w)) - x, h: Math.max(...seen.map(b => b.y + b.h)) - y };
}

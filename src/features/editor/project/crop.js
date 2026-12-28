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

/* Franjas de los bordes, en los cuatro lados, a partir de varios cuadros RGBA. Una fila o columna es franja si
   en todos los cuadros es del mismo color que su orilla (negro, blanco, gris…).
   text: admite además las que llevan letras o iconos quietos, siempre que dentro haya imagen en movimiento.
   null = no queda imagen. */
const TOL = 28;
export function contentBox(frames, W, H, { text = false } = {}) {
  const [first] = frames, moves = new Uint8Array(W * H);
  for (const f of frames) for (let p = 0, i = 0; p < moves.length; p++, i += 4)
    if (Math.abs(f[i] - first[i]) > TOL || Math.abs(f[i + 1] - first[i + 1]) > TOL || Math.abs(f[i + 2] - first[i + 2]) > TOL) moves[p] = 1;
  if (text && !moves.includes(1)) text = false;
  /* at(k) = píxel k de la línea; devuelve si esa línea es franja del color ref */
  const bar = (at, size, ref) => {
    let other = 0, moving = 0;
    for (let k = 0; k < size; k++) {
      const p = at(k), i = p * 4;
      moving += moves[p];
      for (const f of text ? [first] : frames)
        if (Math.abs(f[i] - ref[0]) > TOL || Math.abs(f[i + 1] - ref[1]) > TOL || Math.abs(f[i + 2] - ref[2]) > TOL) { other++; break; }
    }
    return other <= size * (text ? .45 : .02) && (!text || moving <= size * .01);
  };
  /* cuántas líneas sobran desde una orilla; las 3 primeras pueden traer una raya suelta de la compresión */
  const trim = (line, count, size) => {
    for (let start = 0; start < Math.min(3, count); start++) {
      const at = line(start), seen = [0, 1, 2].map(c => Array.from({ length: size }, (_, k) => first[at(k) * 4 + c]).sort((a, b) => a - b)[size >> 1]);
      let n = start;
      while (n < count && bar(line(n), size, seen)) n++;
      /* orla: líneas pegadas a la franja que aún son mezcla de ella con la imagen (máximo 4) */
      const far = i => {
        const at = line(i);
        let sum = 0;
        for (const f of frames) for (let k = 0; k < size; k++) { const p = at(k) * 4; sum += Math.abs(f[p] - seen[0]) + Math.abs(f[p + 1] - seen[1]) + Math.abs(f[p + 2] - seen[2]); }
        return sum / (size * frames.length * 3);
      };
      if (n > start) {
        for (let extra = 0; extra < 4 && n + 6 < count; extra++) {
          const inside = far(n + 5);
          if (inside < 12 || far(n) > inside * .6) break;
          n++;
        }
        return n;
      }
    }
    return 0;
  };
  const top = trim(y => x => y * W + x, H, W);
  if (top === H) return null;
  const bottom = trim(y => x => (H - 1 - y) * W + x, H - top, W), h = H - top - bottom;
  const left = trim(x => y => (top + y) * W + x, W, h);
  const right = trim(x => y => (top + y) * W + W - 1 - x, W - left, h), w = W - left - right;
  return w > 0 && h > 0 ? { x: left / W, y: top / H, w: w / W, h: h / H } : null;
}

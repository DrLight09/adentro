/* Única función de composición: la usan la vista previa y la exportación. turn = cuartos de giro. */
export const sizeOf = (image, c) => c.turn % 2 ? [image.height, image.width] : [image.width, image.height];
/* tamaño de salida: con formato elegido, el lado largo del original se conserva */
export function frameSize(image, c) {
  const [w, h] = sizeOf(image, c), L = Math.max(w, h);
  const out = !c.ratio ? [w, h] : c.ratio < 1 ? [L * c.ratio, L] : [L, L / c.ratio];
  return out.map(n => 2 * Math.round(n / 2));
}
export function paint(g, image, c) {
  const { width: W, height: H } = g.canvas, [w, h] = sizeOf(image, c), k = (c.fill ? Math.max : Math.min)(W / w, H / h);
  g.fillStyle = '#000'; g.fillRect(0, 0, W, H);
  g.save(); g.translate(W / 2, H / 2); g.scale(c.flip ? -k : k, k); g.rotate((c.turn || 0) * Math.PI / 2);
  g.drawImage(image, -image.width / 2, -image.height / 2); g.restore();
}

/* Única composición: la usan la vista previa y la exportación. turn = cuartos de giro. */
const even = n => Math.max(2, 2 * Math.round(n / 2));
export const turned = (size, c) => c.turn % 2 ? [size.height, size.width] : [size.width, size.height];
const WHOLE = { x: 0, y: 0, w: 1, h: 1 };
/* píxeles que se ven del segmento: girado y después recortado */
export const visible = (size, c) => { const [w, h] = turned(size, c), r = c.crop || WHOLE; return [w * r.w, h * r.h]; };

/* Tamaño de salida de todo el video. La proporción es la del formato elegido o, en «Original», la del primer
   segmento; el lado largo es el mayor de los que se usan. sizeFor(segmento) = { width, height } de su archivo. */
export function outputSize(clips, sizeFor, format) {
  const sizes = clips.map(c => visible(sizeFor(c), c)), [w, h] = sizes[0];
  const long = Math.max(...sizes.flat()), aspect = format.ratio || w / h;
  return (aspect < 1 ? [long * aspect, long] : [long, long / aspect]).map(even);
}
export function limitSize([w, h], long) {
  const k = Math.min(1, long / Math.max(w, h));
  return [even(w * k), even(h * k)];
}
export function paint(g, image, c, format) {
  const { width: W, height: H } = g.canvas, [w, h] = turned(image, c), [vw, vh] = visible(image, c), r = c.crop || WHOLE;
  const k = (format.fill ? Math.max : Math.min)(W / vw, H / vh);
  g.fillStyle = '#000'; g.fillRect(0, 0, W, H);
  g.save(); g.translate(W / 2, H / 2);
  g.beginPath(); g.rect(-vw * k / 2, -vh * k / 2, vw * k, vh * k); g.clip();
  /* el centro del recorte va al centro de la salida */
  g.translate((.5 - r.x - r.w / 2) * w * k, (.5 - r.y - r.h / 2) * h * k);
  g.scale(c.flip ? -k : k, k); g.rotate((c.turn || 0) * Math.PI / 2);
  g.drawImage(image, -image.width / 2, -image.height / 2); g.restore();
}

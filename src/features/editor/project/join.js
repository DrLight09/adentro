/* Une dos videos que comparten un tramo, tomando en lo común el de mejor imagen.
   offset: instante de `b` = instante de `a` + offset (el desfase del comparador).
   Devuelve segmentos { which: 0 | 1, in, out } en orden. */
export const better = (a, b) => (b.w * b.h - a.w * a.h || b.file.size / b.duration - a.file.size / a.duration) > 0 ? 1 : 0;

export function planJoin(a, b, offset) {
  /* todo en el tiempo de `a` */
  const spans = [{ from: 0, to: a.duration }, { from: -offset, to: b.duration - offset }];
  const common = [Math.max(spans[0].from, spans[1].from), Math.min(spans[0].to, spans[1].to)];
  if (common[1] <= common[0]) return null;
  const first = spans[1].from < spans[0].from ? 1 : 0, last = spans[1].to > spans[0].to ? 1 : 0;
  const parts = [[first, spans[first].from, common[0]], [better(a, b), ...common], [last, common[1], spans[last].to]];
  const out = [];
  for (const [which, from, to] of parts) {
    if (to - from < .2) continue;   // un resto de décimas no vale un corte
    const previous = out.at(-1);
    if (previous?.which === which) previous.to = to;
    else out.push({ which, from: previous ? previous.to : from, to });
  }
  return out.map(({ which, from, to }) => ({ which, in: Math.max(0, from + (which ? offset : 0)), out: to + (which ? offset : 0) }));
}

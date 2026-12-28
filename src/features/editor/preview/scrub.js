/* Mover la barra como en un editor. Pedir cada cuadro por separado obliga a decodificar desde el fotograma
   clave anterior (cientos de cuadros por cada movimiento). Aquí el decodificador sigue abierto y los cuadros
   ya decodificados se guardan: avanzar poco a poco cuesta un cuadro y retroceder, casi nunca nada.
   open(source) → { keyBefore(t): Promise<instante>, frames(desde): iterador de {canvas, timestamp, duration} } */
const AHEAD = 1.5;          // s: más lejos que esto conviene saltar a otro fotograma clave
const MEMORY = 128 << 20;   // bytes de cuadros guardados
const covers = (f, t) => f.timestamp + f.duration > t + 1e-4;

export function createScrubber(open, draw, memory = MEMORY) {
  const cache = [], readers = new Map();   // cache: del más viejo al más nuevo
  let bytes = 0, wanted = null, current = null, running = false, turn = 0, used = 0;

  const size = f => f.canvas.width * f.canvas.height * 4;
  const find = (source, t) => cache.find(f => f.source === source && f.timestamp <= t + 1e-4 && covers(f, t));
  function keep(source, f) {
    if (cache.some(c => c.source === source && c.timestamp === f.timestamp)) return;
    cache.push({ source, canvas: f.canvas, timestamp: f.timestamp, duration: f.duration });
    bytes += size(f);
    while (bytes > memory && cache.length > 1) bytes -= size(cache.shift());
  }
  const near = (source, t) => current?.source === source && t >= current.at - 1e-4 && t - current.at < AHEAD;
  function release() { current?.it.return(); current = null; }

  async function run() {
    const me = turn;
    let shown = null, drawn = 0;   // instante en pantalla
    const show = (frame, meta) => { draw(frame.canvas, meta); shown = frame.timestamp; drawn = performance.now(); };
    running = true;
    try {
      while (wanted && me === turn) {
        const job = wanted, hit = find(job.source, job.t);
        if (hit) { show(hit, job.meta); if (wanted === job) wanted = null; continue; }
        let fresh = false;
        if (!near(job.source, job.t)) {
          release();
          const reader = readers.get(job.source) || readers.set(job.source, open(job.source)).get(job.source);
          const key = await reader.keyBefore(job.t);
          if (me !== turn) return;
          current = { source: job.source, it: reader.frames(key), at: key };
          fresh = true;
        }
        for (let target = job; ;) {
          const { value, done } = await current.it.next();
          if (me !== turn) return;
          if (done) {   // pedido más allá del último cuadro: se queda el último
            current = null;
            const last = cache.reduce((a, f) => f.source === target.source && !(a?.timestamp > f.timestamp) ? f : a, null);
            if (last) show(last, target.meta);
            if (wanted === target) wanted = null;
            break;
          }
          keep(target.source, value);
          current.at = value.timestamp + value.duration;
          const latest = wanted;
          if (latest !== target) {   // el dedo siguió moviéndose
            if (latest.source === target.source && (near(latest.source, latest.t) && latest.t >= value.timestamp)) target = latest;
            else { if (fresh) show(value, target.meta); break; }
          }
          if (covers(value, target.t)) { show(value, target.meta); if (wanted === target) wanted = null; break; }
          /* salto largo: se ve movimiento desde el primer cuadro mientras se llega */
          const moving = performance.now() - used < 150, useful = shown === null || value.timestamp > shown || target.t - value.timestamp < 0.5;
          if (shown === null || (moving && useful && performance.now() - drawn > 60)) show(value, target.meta);
          fresh = false;
        }
      }
    } catch (e) { console.error(e); release(); wanted = null; }
    finally { if (me === turn) running = false; }
  }

  return {
    seek(source, t, meta) { used = performance.now(); wanted = { source, t, meta }; if (!running) run(); },
    busy: () => running || performance.now() - used < 400,
    /* antes de reproducir: suelta el decodificador y la memoria */
    stop() { turn++; running = false; wanted = null; release(); cache.length = 0; bytes = 0; },
  };
}

/* Reproductor sobre lienzo (WebCodecs): sin <video>. El siguiente tramo se decodifica antes de llegar a él,
   venga del mismo archivo o de otro. */
import { CanvasSink, AudioBufferSink, EncodedPacketSink } from 'mediabunny';
import { createScrubber } from './scrub.js';
import { paint, outputSize, limitSize } from '../compose/paint.js';
import { runs, indexAt, startOf, lengthOf } from '../timing/timeline.js';

/* lado largo de la vista previa: la pantalla del teléfono no muestra más, y decodificar en grande traba */
const PREVIEW = 960;
const small = s => s.width > s.height ? { width: Math.min(PREVIEW, s.width) } : { height: Math.min(PREVIEW, s.height) };
const nextPaint = () => new Promise(requestAnimationFrame);
export function createPlayer(canvas, sources) {
  const g = canvas.getContext('2d'), video = new WeakMap(), audio = new WeakMap();
  const sinkOf = (map, source, make) => map.get(source) || map.set(source, make()).get(source);
  const pictures = s => sinkOf(video, s, () => new CanvasSink(s.video, small(s)));
  const sounds = s => sinkOf(audio, s, () => new AudioBufferSink(s.audio));
  let session = 0, ctx, nodes = new Set(), ready = null;
  const keyOf = r => [r.input, r.in, r.out].join('|');
  const rest = (clips, from) => runs(clips).filter(r => r.at + lengthOf(r) > from + 1e-3).map(r => {
    const skip = Math.max(0, from - r.at);
    return { ...r, in: r.in + skip * r.speed, at: r.at + skip };
  });
  const start = r => {
    const source = sources.get(r.input), it = pictures(source).canvases(source.zero + r.in, source.zero + r.out);
    return { it, source, first: it.next(), key: keyOf(r) };
  };
  const drop = () => { ready?.it.return(); ready = null; };
  function prepare({ clips }, from) {
    drop();
    const [r] = rest(clips, from);
    if (r) { ready = start(r); ready.first.catch(() => {}); }
  }

  function draw(image, { clips, format }, c) {
    const [w, h] = limitSize(outputSize(clips, x => sources.get(x.input), format), PREVIEW);
    if (canvas.width !== w || canvas.height !== h) Object.assign(canvas, { width: w, height: h });
    paint(g, image, c, format);
  }
  const scrub = createScrubber(source => {
    const packets = new EncodedPacketSink(source.video), sink = new CanvasSink(source.video, small(source));   // sin poolSize: los cuadros se guardan
    return {
      keyBefore: async t => (await packets.getKeyPacket(t, { verifyKeyPackets: true }) || await packets.getFirstPacket()).timestamp,
      frames: from => sink.canvases(from),
    };
  }, (image, { project, clip }) => draw(image, project, clip));
  /* t es un instante del archivo del segmento i */
  function seek(t, project, i) {
    const clip = project.clips[i], source = sources.get(clip.input);
    drop();
    scrub.seek(source, source.zero + t, { project, clip });
  }
  function stop() { session++; for (const n of nodes) n.stop(); nodes.clear(); }

  async function play(state, from, onTime, onEnd) {
    stop(); scrub.stop();
    const me = session, { clips } = state, total = startOf(clips, clips.length);
    ctx ||= new AudioContext(); await ctx.resume();
    const list = rest(clips, from), open = start;
    const prepared = ready?.key === keyOf(list[0]) ? ready : null;
    if (prepared) ready = null; else drop();
    let now = prepared || open(list[0]);
    await now.first;
    if (me !== session) return now.it.return();
    const base = ctx.currentTime + 0.03 - from, clock = () => ctx.currentTime - base;
    const listen = async () => {
      for (const r of list) {
        const source = sources.get(r.input);
        if (!source.canHear || r.mute) continue;
        for await (const { buffer, timestamp } of sounds(source).buffers(source.zero + r.in, source.zero + r.out)) {
          const t = timestamp - source.zero, skip = Math.max(0, r.in - t), length = Math.min(buffer.duration, r.out - t) - skip;
          const when = r.at + (t + skip - r.in) / r.speed;
          while (me === session && when - clock() > 1) await new Promise(ok => setTimeout(ok, 200));
          if (me !== session) return;
          if (length <= 0) continue;
          const node = new AudioBufferSourceNode(ctx, { buffer, playbackRate: r.speed });
          node.connect(ctx.destination); node.onended = () => nodes.delete(node); nodes.add(node);
          node.start(Math.max(ctx.currentTime, base + when), skip, length);
        }
      }
    };
    listen().catch(console.error);
    let shown = 0;
    for (let k = 0; k < list.length; k++) {
      const r = list[k], next = list[k + 1] && open(list[k + 1]);
      for (let s = await now.first; !s.done; s = await now.it.next()) {
        const t = r.at + Math.max(0, s.value.timestamp - now.source.zero - r.in) / r.speed;
        while (me === session && clock() < t) await nextPaint();
        if (me !== session) { now.it.return(); next?.it.return(); return; }
        /* atrasado se salta cuadros, pero nunca deja la imagen congelada */
        if (clock() - t < 0.15 || clock() - shown > 0.1) { shown = clock(); draw(s.value.canvas, state, clips[indexAt(clips, t + 1e-4)]); }
        onTime(Math.min(total, Math.max(from, clock())));
      }
      now = next;
    }
    while (me === session && clock() < total) await nextPaint();
    if (me === session) { onTime(total); onEnd(); }
  }
  return { seek, play, stop, prepare, busy: scrub.busy, close() { stop(); drop(); scrub.stop(); ctx?.close(); } };
}

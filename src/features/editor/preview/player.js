/* Reproductor sobre lienzo (WebCodecs): sin <video>. El siguiente tramo se decodifica antes de llegar a él. */
import { Input, BlobSource, CanvasSink, AudioBufferSink, ALL_FORMATS } from 'mediabunny';
import { paint, frameSize } from '../compose/paint.js';
import { runs, locate, startOf, lengthOf } from '../timing/timeline.js';

const nextPaint = () => new Promise(requestAnimationFrame);
export async function createPlayer(file, canvas) {
  const input = new Input({ source: new BlobSource(file), formats: ALL_FORMATS });
  const video = await input.getPrimaryVideoTrack(), audio = await input.getPrimaryAudioTrack();
  if (!video || !await video.canDecode()) throw new Error('video no decodificable');
  const zero = await video.getFirstTimestamp(), duration = await input.computeDuration() - zero;
  const sink = new CanvasSink(video), sound = audio && await audio.canDecode() ? new AudioBufferSink(audio) : null;
  const g = canvas.getContext('2d');
  let session = 0, ctx, nodes = new Set(), wanted, busy = false;

  function draw(image, clips, c) {
    const [w, h] = frameSize(image, clips[0]);
    if (canvas.width !== w || canvas.height !== h) Object.assign(canvas, { width: w, height: h });
    paint(g, image, c);
  }
  /* mientras se arrastra solo importa la última posición pedida */
  async function seek(t, clips, i) {
    wanted = [t, clips, i];
    if (busy) return;
    busy = true;
    try {
      while (wanted) {
        const [at, list, k] = wanted; wanted = null;
        const shot = await sink.getCanvas(zero + at);
        if (shot) draw(shot.canvas, list, list[k]);
      }
    } finally { busy = false; }
  }
  function stop() { session++; wanted = null; for (const n of nodes) n.stop(); nodes.clear(); }

  async function play(clips, from, onTime, onEnd) {
    stop();
    const me = session, total = startOf(clips, clips.length);
    ctx ||= new AudioContext(); await ctx.resume();
    const list = runs(clips).filter(r => r.at + lengthOf(r) > from + 1e-3).map(r => {
      const skip = Math.max(0, from - r.at);
      return { ...r, in: r.in + skip * r.speed, at: r.at + skip };
    });
    const open = r => { const it = sink.canvases(zero + r.in, zero + r.out); return { it, first: it.next() }; };
    let now = open(list[0]);
    await now.first;
    if (me !== session) return now.it.return();
    const base = ctx.currentTime + 0.1 - from, clock = () => ctx.currentTime - base;
    const listen = async () => {
      for (const r of list) {
        if (!sound || r.mute) continue;
        for await (const { buffer, timestamp } of sound.buffers(zero + r.in, zero + r.out)) {
          const t = timestamp - zero, skip = Math.max(0, r.in - t), length = Math.min(buffer.duration, r.out - t) - skip;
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
    for (let k = 0; k < list.length; k++) {
      const r = list[k], next = list[k + 1] && open(list[k + 1]);
      for (let s = await now.first; !s.done; s = await now.it.next()) {
        const t = r.at + Math.max(0, s.value.timestamp - zero - r.in) / r.speed;
        while (me === session && clock() < t) await nextPaint();
        if (me !== session) { now.it.return(); next?.it.return(); return; }
        if (clock() - t < 0.15) draw(s.value.canvas, clips, clips[locate(clips, t + 1e-4, [r.in, r.out]).i]);
        onTime(Math.min(total, Math.max(from, clock())));
      }
      now = next;
    }
    while (me === session && clock() < total) await nextPaint();
    if (me === session) { onTime(total); onEnd(); }
  }
  return { duration, seek, play, stop, close() { stop(); ctx?.close(); input.dispose(); } };
}

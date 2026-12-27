/* Comparador unificado: cabecera con modos, escenario, transporte y panel de datos. */
import { combine } from '../../editor/export/combine.js';
import { openMontage } from '../../editor/ui/editor.js';
import { planJoin } from '../../editor/project/join.js';
import { findPlace } from '../analysis/place.js';
import { h, icon, mount } from '../../../shared/dom.js';
import * as fmt from '../../../shared/format.js';
import { matchPair, LEVELS } from '../analysis/match.js';
import { sharedPart } from '../analysis/overlap.js';
import { measureFps, waitFor } from '../analysis/probe.js';
import { sameMoment, findAnywhere, needsMoment } from '../analysis/moment.js';
import { removeItems } from '../library.js';
import { measure, qualityTable } from '../quality-view.js';
import { similarity } from '../analysis/quality/image.js';
import { createStage, letter } from './stage.js';
import { createPlayer } from './player.js';
import { frameIndex } from './sync-math.js';
import { hasAudio, frameTimes, averageFps } from '../analysis/tracks.js';
import { fillPanel } from './panel.js';

const MODES = [['side', 'Lado a lado'], ['curtain', 'Cortina'], ['flip', 'Alternar'], ['diff', 'Diferencia']];
const HINTS = { diff: 'Lo negro es idéntico; lo que brilla es distinto.', side: '', curtain: 'Arrastra el divisor.', flip: 'Toca la imagen para cambiar de archivo.' };
const SURE = .97, GOOD = .9;   // parecido mínimo para fiarse de un desfase
const stamp = t => `${Math.floor(t / 60)}:${(t % 60).toFixed(3).padStart(6, '0').replace('.', ',')}`;
const wide = () => matchMedia('(min-width: 800px)').matches;

const remembered = new Map();

export function createCompare({ onClose }) {
  const root = h('section', { class: 'cmpv', hidden: true });
  let session = null;

  function open(items, options = {}) {
    close();
    /* se cargan cuatro a la vez; los demás del grupo quedan en las listas para traerlos */
    const L = options.shown || items.slice(0, 4), rest = items.filter(i => !L.includes(i));
    const swap = (slot, file, pair = [0, slot === 0 ? 1 : slot]) => {
      const shown = L.slice(); shown[slot] = file;
      open(items, { ...options, shown, pair, mode: stage.view.mode, measure: false });
    };
    const bring = () => rest.map((it, j) => [L.length + j, `Traer: ${it.file.name}`]);
    let player = null;
    const frames = [];
    const offsetsNow = L.map(() => 0);
    const stage = createStage(L, { offsets: offsetsNow, playing: () => !!player?.playing, busy: () => !!player?.busy }), urls = stage.urls, videos = L.some(i => i.timed);
    const s = session = { L, stage, alive: true, search: 0 };
    player = s.player = createPlayer(L, stage.media, () => tick(), offsetsNow, { frames, onSettled: () => stage.screen.present(true) });

    const btn = (text, onclick, cls = '') => h('button', { type: 'button', class: 'cmpv-btn ' + cls, text, onclick });
    const iconBtn = (name, label, onclick) => h('button', { type: 'button', class: 'vz-dark', 'aria-label': label, title: label, onclick }, icon(name));
    const pick = (label, list, value, onchange) => {
      const el = h('select', { class: 'cmpv-select', 'aria-label': label, onchange: () => onchange(+el.value) }, list.map(([v, t]) => new Option(t, v)));
      el.value = value;
      return el;
    };
    const status = h('p', { class: 'cmpv-status', role: 'status' });
    const say = (text, retry) => {
      status.textContent = text;
      if (retry) status.append(' ', h('button', { type: 'button', class: 'cmpv-btn', text: 'Reintentar', onclick: retry }));
    };

    /* cabecera */
    const tabs = MODES.map(([mode, text]) => btn(text, () => setMode(mode)));
    const panel = h('aside', { class: 'cmpv-panel', 'aria-label': 'Datos de la comparación' });
    const panelBtn = iconBtn('info', 'Datos y acciones (I)', () => showPanel(panel.hidden));
    function showPanel(on) { panel.hidden = !on; panelBtn.setAttribute('aria-pressed', String(on)); }
    const full = document.fullscreenEnabled ? btn('Pantalla completa', () => document.fullscreenElement ? document.exitFullscreen() : root.requestFullscreen().catch(() => {}), 'cmpv-full') : null;
    const names = L.map((it, k) => [k, `${letter(k)} · ${it.file.name}`]);
    const pairA = pick('Primer archivo', names, 0, v => v < L.length ? setPair(v, stage.view.b) : swap(stage.view.a, rest[v - L.length], [stage.view.a, stage.view.b]));
    const pairB = pick('Segundo archivo', names, 1, v => v < L.length ? setPair(stage.view.a, v) : swap(stage.view.b, rest[v - L.length], [stage.view.a, stage.view.b]));
    const others = rest.length ? [pick('Cambiar el archivo ' + letter(L.length - 1), [[-1, `Otros ${rest.length} archivos…`], ...rest.map((it, j) => [j, it.file.name])], -1, j => j >= 0 && swap(L.length - 1, rest[j]))] : [];
    const pair = h('div', { class: 'cmpv-pair', hidden: true }, pairA, h('span', { text: 'y' }), pairB);

    /* transporte */
    const play = btn('Reproducir', () => player.toggle(), 'cmpv-play');
    const clock = h('span', { class: 'cmpv-clock' });
    const seek = h('input', { type: 'range', class: 'cmpv-seek', min: 0, step: .01, 'aria-label': 'Instante', oninput: () => { const t = +seek.value; player.pause(); player.seek(t); } });   // leer antes: pausar repinta la barra
    const step = dir => player.step(dir);
    const sound = pick('Sonido', [[-1, 'Sin sonido']], -1, k => player.listen(k));
    sound.disabled = true;
    /* solo se ofrece el sonido de lo que de verdad tiene pista de audio */
    Promise.all(L.map(it => it.audio ? true : it.timed ? hasAudio(it.file) : false)).then(list => {
      list.forEach((yes, k) => { if (L[k].timed && yes !== false) sound.add(new Option('Sonido de ' + letter(k), k)); });
      sound.disabled = sound.options.length < 2;
      if (sound.disabled) sound.options[0].text = 'Sin pista de audio';
    });
    const zoom = h('input', { type: 'range', min: 1, max: 8, step: .1, value: 1, 'aria-label': 'Zoom', oninput: () => setZoom(+zoom.value) });
    const zoomTxt = h('span', { class: 'cmpv-clock', text: '1×' });
    function setZoom(z) {
      stage.set(z <= 1.01 ? { zoom: 1, x: 50, y: 50 } : { zoom: z });
      zoom.value = stage.view.zoom; zoomTxt.textContent = stage.view.zoom.toLocaleString('es-CO', { maximumFractionDigits: 1 }) + '×';
    }
    stage.onZoom = setZoom;

    /* desfase */
    const alignable = L[0].video && L.some((it, k) => k && it.video);
    const offsetInputs = [];
    const offsetRows = L.flatMap((it, k) => {
      if (!k || !it.video) return [];
      const input = offsetInputs[k] = h('input', { type: 'number', step: .05, value: 0, class: 'cmpv-num', 'aria-label': 'Desfase de ' + letter(k) + ' en segundos', onchange: () => {
        /* en segundos; más allá de la duración no queda nada que comparar y parecía que «no hacía nada» */
        const typed = +input.value || 0, low = Math.ceil(1 - L[0].duration), high = Math.floor(it.duration - 1);
        const value = Math.min(high, Math.max(low, typed));
        if (value !== typed) { input.value = value; say(`El desfase va en segundos y aquí solo puede ir de ${low} a ${high}.`); }
        touched.add(k); player.setOffset(k, value); remember(k, value, true);
      } });
      const nudge = dir => hold((dir > 0 ? '+' : '−') + '1 cuadro', () => { touched.add(k); input.value = Math.round((player.offsets[k] + dir / (it.fps || 30)) * 1000) / 1000; player.setOffset(k, +input.value); remember(k, +input.value, true); });
      return [h('div', { class: 'cmpv-offset' }, h('span', { text: `Desfase ${letter(k)} (s)` }), nudge(-1), input, nudge(1), btn('Alinear solo', () => autoAlign(k, true)), btn('Buscar parte repetida', () => findPart(k)), btn('Unir lo mejor', () => {
        const plan = planJoin(L[0], L[k], player.offsets[k]);
        if (!plan) return say('Con este desfase no comparten ningún tramo.');
        player.pause();
        say('Abro el editor con la unión. Revisa los cortes antes de exportar.');
        openMontage([L[0].file, L[k].file], plan);
      }))];
    });
    const offsets = h('div', { class: 'cmpv-offsets', hidden: true }, offsetRows);
    const offsetBtn = alignable ? btn('Desfase', () => { offsets.hidden = !offsets.hidden; offsetBtn.setAttribute('aria-pressed', String(!offsets.hidden)); }) : null;

    const touched = new Set(), weak = new Set();
    /* mantener pulsado repite, cada vez más rápido */
    function hold(label, step) {
      let timer;
      const stop = () => clearTimeout(timer);
      const run = wait => { step(); timer = setTimeout(() => s.alive && run(Math.max(30, wait * .85)), wait); };
      const b = btn(label, () => {});
      b.onclick = e => { if (!e.detail) step(); };   // teclado
      b.onpointerdown = e => { if (e.button) return; b.setPointerCapture(e.pointerId); step(); timer = setTimeout(() => run(200), 400); };
      b.onpointerup = b.onpointercancel = b.onlostpointercapture = stop;
      b.oncontextmenu = e => e.preventDefault();
      b.classList.add('cmpv-hold');
      return b;
    };
    /* el desfase se guarda: al volver a abrir la pareja no se busca de nuevo */
    const store = () => window.Visor.analysis;
    const key = k => 'moment|' + [L[0], L[k]].map(i => `${i.file.name}|${i.file.size}|${i.file.lastModified}${i.turned ? '|espejo' : ''}`).join('|');
    /* voltear: afecta a lo que se ve, a cortina y diferencia, a las medidas y a «Alinear solo» */
    const turn = (k, on) => { L[k].turned = on; stage.media[k].toggleAttribute('data-turned', on); if (on) stage.media[k].dataset.turned = '1'; player.seek(player.time); };
    /* cada comparación empieza sin voltear: los archivos y sus elementos se reutilizan */
    L.forEach((it, k) => { it.turned = false; delete stage.media[k].dataset.turned; });
    const turnButtons = L.flatMap((it, k) => {
      if (!k || it.audio) return [];
      const b = btn('Voltear ' + letter(k), () => { turn(k, !L[k].turned); b.setAttribute('aria-pressed', String(L[k].turned)); });
      let same = false;
      try { same = !!matchPair(L[0], it, LEVELS.loose)?.mirrored; } catch { /* sin firmas: se voltea a mano */ }
      b.setAttribute('aria-pressed', 'false');
      if (same) queueMicrotask(() => { turn(k, true); b.setAttribute('aria-pressed', 'true'); });   // ya se sabe que está en espejo
      return [b];
    });
    const remember = (k, offset, manual) => store()?.put(key(k), { offset, quality: 1, manual }).catch(() => {});
    async function autoAlign(k, force) {
      try {
        const name = letter(k);
        const saved = await store()?.get(key(k)).catch(() => null);
        if (!s.alive || (!force && touched.has(k))) return;
        let r = saved && !(force && saved.manual) ? saved : null;
        if (!r) say(`Buscando el mismo momento de ${name}…`);
        r ||= await sameMoment(L[0], L[k], { force: force && weak.has(k), progress: p => { if (s.alive) say(`Buscando el mismo momento de ${name}… ${Math.round(p * 100)} %`); } });
        if (!s.alive || (!force && touched.has(k))) return;
        /* a pedido del usuario se busca en todo el video, no solo donde suele estar */
        if (force && (!r || r.quality < GOOD)) {
          const far = await findAnywhere(L[0], L[k], { stopped: () => !s.alive, progress: p => { if (s.alive) say(`No estaba donde suele: buscando en todo ${name}… ${Math.round(p * 100)} %`); } });
          if (!s.alive) return;
          if (far && far.quality >= GOOD) r = far;
        }
        weak.delete(k);
        if (!r || r.quality < GOOD) weak.add(k);
        else if (!saved?.manual || force) remember(k, r.offset, false);
        if (!r || r.quality < GOOD) return say(`No encontré el mismo momento en ${name}. Puedes reintentar o usar «Desfase».`, () => autoAlign(k, true));
        offsetInputs[k].value = r.offset; player.setOffset(k, r.offset); player.seek(player.start);
        say(`${name} alineado (${r.offset.toLocaleString('es-CO')} s). Se compara solo el tramo común.${r.quality >= SURE ? '' : ' Revísalo a ojo.'}`);
      } catch (e) { if (s.alive) say('No pude alinear: ' + e.message, () => autoAlign(k, true)); }
    }
    let finding = false;
    async function findPart(k) {
      if (finding) return;
      finding = true;
      const A = letter(0), B = letter(k), at = fmt.duration;
      try {
        player.pause();
        const r = await sharedPart(L[0], L[k], { stopped: () => !s.alive, progress: p => { if (s.alive) say(`Buscando la parte repetida (puede tardar varios minutos)… ${Math.round(p * 100)} %`); } });
        if (!s.alive) return;
        if (!r) return say(`No encontré un tramo repetido entre ${A} y ${B}.`);
        const offset = r.b - r.a;
        touched.add(k); offsetInputs[k].value = offset; player.setOffset(k, offset); remember(k, offset, true); player.seek(r.a);
        /* plan de unión: primero el que empieza antes en la historia */
        const [head, tail, join, from] = r.a >= r.b ? [A, B, r.a, r.b] : [B, A, r.b, r.a];
        say(`Se repite unos ${at(r.length)}: ${A} ${at(r.a)}–${at(r.a + r.length)} = ${B} ${at(r.b)}–${at(r.b + r.length)}. Para unirlos: ${head} desde el inicio hasta ${at(join)} y luego ${tail} desde ${at(from)}.`);
      } catch (e) { if (s.alive) say('No pude buscarla: ' + e.message); }
      finally { finding = false; }
    }
    async function alignAll() {
      for (let k = 1; k < L.length && s.alive; k++) if (L[0].video && L[k].video && (needsMoment(L[0], L[k]) || await store()?.get(key(k)).catch(() => null))) await autoAlign(k);
    }

    function tick() {
      seek.min = player.start; seek.max = player.duration || 1; seek.value = player.time;
      clock.textContent = player.playing ? `${fmt.duration(Math.floor(player.time - player.start), 'auto')} / ${fmt.duration(player.duration - player.start, 'auto')}`
        : stamp(player.time);
      play.textContent = player.playing ? 'Pausa' : 'Reproducir';
    }
    /* medidas de calidad, y parecido SSIM/PSNR de los dos elegidos con el desfase que se esté usando */
    const quality = h('div', { class: 'cmpv-quality' });
    const measureBtn = h('button', { type: 'button', class: 'btn primary', text: '¿Cuál tiene mejor calidad?', onclick: () => runQuality() });
    async function fidelity(a, b) {
      const [x, y] = [L[a], L[b]];
      if (x.audio || y.audio || x.unreadable || y.unreadable) return null;
      if (x.video !== y.video) return 'No calculo SSIM entre una imagen y un video.';
      const at = stage.view.place;
      if (!at && Math.abs(x.w / x.h - y.w / y.h) / (x.w / x.h) > .02) return 'No calculo SSIM porque tienen proporciones distintas.';
      const small = x.w * x.h <= y.w * y.h ? x : y, k = Math.min(1, 1280 / Math.max(small.w, small.h));
      const w = Math.max(8, Math.round(small.w * k)), hh = Math.max(8, Math.round(small.h * k));
      const shift = player.offsets[b] - player.offsets[a], res = [];
      const load = async i => {
        const el = h(L[i].video ? 'video' : 'img', { muted: true, preload: 'auto' });
        const ready = waitFor(el, L[i].video ? 'loadeddata' : 'load');
        el.src = urls[i];
        await ready;
        return el;
      };
      const ea = await load(a), eb = await load(b);
      const common = (el, i) => {
        if (at?.base !== i) return el;
        const W = el.videoWidth || el.naturalWidth, H = el.videoHeight || el.naturalHeight;
        const c = h('canvas', { width: Math.round(at.w * W), height: Math.round(at.h * H) });
        c.getContext('2d').drawImage(el, at.x * W, at.y * H, at.w * W, at.h * H, 0, 0, c.width, c.height);
        return c;
      };
      try {
        if (!x.video) res.push(similarity(common(ea, a), common(eb, b), w, hh));
        else {
          const lo = Math.max(0, -shift), hi = Math.min(x.duration, y.duration - shift);
          if (hi - lo < 1) return 'No comparten un tramo en común: no hay fotogramas que comparar.';
          for (let i = 0; i < 5 && s.alive; i++) {
            const t = lo + (hi - lo) * (i + .5) / 5;
            for (const [el, time] of [[ea, t], [eb, t + shift]]) { const seeked = waitFor(el, 'seeked'); el.currentTime = time; await seeked; }
            res.push({ ...similarity(common(ea, a), common(eb, b), w, hh), t: t - player.offsets[a] });
          }
        }
      } finally { for (const el of [ea, eb]) { el.removeAttribute('src'); el.load?.(); } }
      if (!res.length) return null;
      const mse = res.reduce((t, r) => t + r.mse, 0) / res.length, ssim = res.reduce((t, r) => t + r.ssim, 0) / res.length;
      const n = (v, d) => v.toLocaleString('es-CO', { maximumFractionDigits: d });
      s.worst = x.video ? res.reduce((m, r) => (r.ssim < m.ssim ? r : m)).t : null;
      return `SSIM ${n(ssim, 4)} (1 = idénticos) y PSNR ${mse ? n(10 * Math.log10(65025 / mse), 1) + ' dB' : 'infinito'} entre ${letter(a)} y ${letter(b)}` +
        (x.video ? `, en 5 momentos${Math.abs(shift) > .04 ? ` con desfase de ${n(shift, 2)} s` : ''}.` : '.');
    }
    /* el resultado se recuerda mientras la app siga abierta */
    const measured = L.map(it => `${it.file.name}|${it.file.size}|${it.file.lastModified}`).join('~');
    function showQuality({ fid, worst, reports }) {
      s.worst = worst;
      mount(quality, ...[fid ? h('p', { class: 'cmpv-ssim', text: fid }) : null, fid && worst != null ? h('button', { type: 'button', class: 'btn', text: 'Ver el momento más distinto', onclick: () => { player.pause(); player.seek(worst); setMode('diff'); } }) : null, qualityTable(reports, L.map((_, i) => letter(i)))]);
      measureBtn.textContent = 'Volver a medir';
    }
    async function runQuality() {
      const id = s.measure = (s.measure || 0) + 1, stale = () => !s.alive || id !== s.measure;
      const { a, b } = stage.view;
      measureBtn.disabled = true;
      const line = text => mount(quality, h('p', { role: 'status', text }));
      try {
        line('Midiendo…');
        const reports = [];
        for (const [i, it] of L.entries()) {
          try { reports.push(await measure(it, t => { if (!stale()) line(`${letter(i)}: ${t}`); })); }
          catch (e) { reports.push({ rows: [], notes: [e.message || 'No pude medirlo.'] }); }
          if (stale()) return;
        }
        await alignAll();
        if (stale()) return;
        line('Calculando el parecido…');
        const fid = await fidelity(a, b).catch(() => 'No pude comparar los fotogramas. Toca «Volver a medir» para reintentar.');
        if (stale()) return;
        const result = { fid, worst: s.worst, reports };
        remembered.set(measured, result);
        showQuality(result);
      } catch (e) { if (!stale()) line('No pude terminar la medida: ' + (e.message || e)); }
      finally { if (!stale()) measureBtn.disabled = false; }
    }

    if (remembered.has(measured)) showQuality(remembered.get(measured));

    const refill = () => fillPanel(panel, L, stage.view, {
      extra: [h('p', { class: 'cmpv-like', text: 'Análisis opcional y más lento: mide nitidez, ruido, audio y cuánto difieren, para decidir cuál conservar.' }), measureBtn, quality],
      actions: !options.review,
      keep: async it => { player.pause(); if (await removeItems(L.filter(x => x !== it), (L.length - 1) + ' archivos de esta comparación', [it])) onClose(); },
      remove: async it => { player.pause(); if (await removeItems([it], '«' + it.file.name + '»', L.filter(x => x !== it))) onClose(); },
    });
    function setPair(a, b) {
      if (a === b) b = (a + 1) % L.length;
      /* lo elegido en un lado no aparece en la lista del otro */
      const list = (select, other, value) => { select.replaceChildren(...[...names, ...bring()].filter(([v]) => v !== other).map(([v, text]) => new Option(text, v))); select.value = value; };
      list(pairA, b, a); list(pairB, a, b);
      stage.set({ a, b }); refill();
    }
    function setMode(mode) {
      stage.set({ mode, held: false });
      stage.screen.refresh();
      tabs.forEach((t, i) => t.setAttribute('aria-pressed', String(MODES[i][0] === mode)));
      pair.hidden = L.length === 2 || mode === 'side';
      say(HINTS[mode]);
    }

    /* mantener pulsado avanza cuadro tras cuadro */
    const stepper = (name, label, dir) => {
      let wait, repeat;
      const stop = () => { clearTimeout(wait); clearInterval(repeat); };
      const b = h('button', { type: 'button', class: 'cmpv-btn cmpv-step', onclick: () => step(dir) }, icon(name));
      b.setAttribute('aria-label', label);
      b.addEventListener('pointerdown', () => { wait = setTimeout(() => { repeat = setInterval(() => (s.alive ? step(dir) : stop()), 120); }, 400); });
      for (const ev of ['pointerup', 'pointerleave', 'pointercancel']) b.addEventListener(ev, stop);
      return b;
    };
    /* encaje de un recorte: automático con el cuadro actual, y a mano */
    const gray = m => {
      const w = m.videoWidth || m.naturalWidth, ht = m.videoHeight || m.naturalHeight;
      if (!w) return null;
      const c = h('canvas', { width: 96, height: Math.max(8, Math.round(96 * ht / w)) }), g = c.getContext('2d', { willReadFrequently: true });
      g.drawImage(m, 0, 0, c.width, c.height);
      const p = g.getImageData(0, 0, c.width, c.height).data;
      return { w: c.width, h: c.height, d: Float64Array.from({ length: c.width * c.height }, (_, i) => .3 * p[4 * i] + .59 * p[4 * i + 1] + .11 * p[4 * i + 2]) };
    };
    const fine = h('div', { class: 'cmpv-fine' }), note = h('span', { role: 'status' });
    let link;
    const saved = h('span', { role: 'status' });
    const joinButton = h('button', { type: 'button', class: 'cmpv-btn', hidden: true, text: 'Guardar combinado', onclick: async () => {
      const at = stage.view.place, shift = player.offsets[at.k] - player.offsets[at.base];
      player.pause(); joinButton.disabled = true; saved.textContent = 'Combinando…';
      try {
        const blob = await combine(L[at.base].file, L[at.k].file, at, shift, p => { saved.textContent = `Combinando… ${Math.round(p * 100)} %`; });
        if (link) URL.revokeObjectURL(link);
        link = URL.createObjectURL(blob);
        const name = L[at.k].file.name.replace(/\.[^.]+$/, '') + '-combinado.mp4';
        saved.replaceChildren(h('a', { class: 'cmpv-btn', href: link, download: name }, 'Descargar combinado'));
      } catch (e) { console.error(e); saved.textContent = 'No se pudo combinar: ' + e.message; }
      joinButton.disabled = false;
    } });
    function setPlace(place) {
      stage.set({ place });
      joinButton.hidden = !place || !L[place.base].video || !L[place.k].video;
      saved.replaceChildren();
      fine.replaceChildren(...(place ? [['x', 'Izquierda'], ['y', 'Arriba'], ['w', 'Ancho'], ['h', 'Alto']].map(([k, text]) =>
        h('label', {}, text, h('input', { type: 'range', min: 0, max: 1, step: .002, value: place[k], oninput: e => stage.set({ place: { ...stage.view.place, [k]: +e.target.value } }) }))) : []));
    }
    const fitButton = h('button', { type: 'button', class: 'cmpv-btn', text: 'Encajar recorte', onclick: () => {
      if (stage.view.place) { setPlace(null); fitButton.textContent = 'Encajar recorte'; note.textContent = ''; return; }
      const { a, b } = stage.view, ga = gray(stage.media[a]), gb = gray(stage.media[b]);
      if (!ga || !gb) return;
      const found = [[a, b, findPlace(ga, gb)], [b, a, findPlace(gb, ga)]].filter(f => f[2]).sort((p, q) => q[2].score - p[2].score)[0];
      const ok = found && found[2].score > .8, [base, k, r] = ok ? found : [a, b, { x: 0, y: 0, w: 1, h: 1 }];
      setPlace({ base, k, x: r.x, y: r.y, w: r.w, h: r.h });
      fitButton.textContent = 'Quitar encaje';
      note.textContent = ok ? `${letter(k)} es un pedazo de ${letter(base)}` : 'No lo encontré solo: ajústalo a mano';
    } });

    const review = options.review;
    const decide = review ? h('div', { class: 'cmpv-review' },
      h('div', { class: 'cmpv-nav' }, h('button', { type: 'button', class: 'cmpv-btn', onclick: review.prev }, icon('back')), h('strong', { text: review.title }), h('button', { type: 'button', class: 'cmpv-btn', onclick: review.next }, icon('next'))),
      h('span', { class: 'cmpv-space' }),
      h('span', { text: 'Quedarme con' }),
      ...L.map((it, k) => { const b = btn(letter(k), () => { if (!review.keep(it)) onClose(); }, 'cmpv-keep'); b.setAttribute('aria-label', 'Quedarme con ' + letter(k)); return b; }),
      btn(review.total > 2 ? 'Conservar todos' : 'Conservar ambos', () => { if (!review.keepAll()) onClose(); })) : null;
    if (decide) { const [prev, next] = decide.querySelectorAll('.cmpv-btn'); prev.disabled = !review.hasPrev; next.disabled = !review.hasNext; prev.setAttribute('aria-label', 'Grupo anterior'); next.setAttribute('aria-label', 'Grupo siguiente'); }

    mount(root,
      h('header', { class: 'cmpv-bar' }, iconBtn('back', 'Volver', onClose), h('div', { class: 'cmpv-seg', role: 'group', 'aria-label': 'Modo' }, tabs), h('span', { class: 'cmpv-space' }), full, panelBtn),
      decide,
      h('div', { class: 'cmpv-main' },
        h('div', { class: 'cmpv-center' }, pair, stage.root, status, offsets,
          h('div', { class: 'cmpv-transport' },
            videos ? [play, stepper('back', 'Cuadro anterior', -1), stepper('next', 'Cuadro siguiente', 1), h('div', { class: 'cmpv-time' }, seek, clock), sound, offsetBtn] : null,
            h('label', { class: 'cmpv-zoom' }, 'Zoom', zoom, zoomTxt), ...turnButtons, fitButton, joinButton, saved, note, ...others), fine),
        panel));

    Object.assign(s, { setMode, setZoom, step, showPanel, panel, setHeld: held => { if (stage.view.mode === 'flip') stage.set({ held }); }, refill });
    root.hidden = false;
    setPair(...(options.pair || [0, 1])); setMode(options.mode || 'side'); showPanel(wide() || !!options.measure); refill(); tick();
    if (options.measure) runQuality();
    else alignAll();

    (async () => {
      for (const [k, it] of L.entries()) {
        if (!it.video) continue;
        const times = await frameTimes(it.file);
        if (!s.alive) return;
        if (times) { frames[k] = times; it.fps = averageFps(times); }
        else if (it.fps == null) it.fps = await measureFps(it.file);   // formatos que no se pueden leer: paso por frecuencia
        if (!s.alive) return;
      }
      player.refresh(); refill();
    })();
  }

  function close() {
    if (!session) return;
    session.alive = false;
    session.player.destroy();
    session.stage.destroy();
    session = null;
    if (document.fullscreenElement) document.exitFullscreen().catch(() => {});
    root.replaceChildren();
    root.hidden = true;
  }

  return {
    root, open, close,
    refresh() { session?.refill(); },
    pause() { session?.player.pause(); },
    key(e) {
      const s = session;
      if (!s || e.target.matches('input,select,textarea,.cmpv-handle') || e.ctrlKey || e.metaKey || e.altKey) return;
      const k = e.key.toLowerCase();
      if (k === ' ' && !e.target.matches('button')) s.player.toggle();
      else if (k === 'arrowleft' || k === 'arrowright') { const d = k === 'arrowleft' ? -1 : 1; if (e.shiftKey) s.player.seek(s.player.time + d); else s.step(d); }
      else if ('1234'.includes(k) && k) s.setMode(MODES[+k - 1][0]);
      else if (k === 'b') s.setHeld(true);
      else if (k === 'i') s.showPanel(s.panel.hidden);
      else return;
      e.preventDefault();
    },
    keyup(e) { if (e.key.toLowerCase() === 'b') session?.setHeld(false); },
  };
}

/* Corte previo del bloque elegido: Recortar (queda lo de en medio), Cortar (se quita lo de en medio), Dividir.
   Es una hoja inferior: la vista previa sigue visible arriba. a y b son límites de cuadro. */
import { h, mount } from '../../../shared/dom.js';
import { boundAt } from '../timing/frames.js';
import { svg } from './icons.js';

const MODES = [['trim', 'Recortar'], ['cut', 'Cortar'], ['split', 'Dividir']];

export function precutScreen(host, { clip, source, fmt, preview, apply, closed }) {
  const { bounds } = source, lo = boundAt(bounds, clip.in), hi = boundAt(bounds, clip.out), n = hi - lo;
  const speed = clip.speed || 1, secs = f => (bounds[f] - clip.in) / speed, pct = f => (f - lo) / n * 100 + '%';
  let mode, a, b, active;
  const sheet = h('section', { class: 'ed-sheet', 'aria-label': 'Corte previo' });
  const close = window.Visor.router.openLayer(() => { sheet.remove(); closed(); });
  const button = (icon, label, onclick, text = '') => {
    const el = h('button', { type: 'button', onclick, 'aria-label': label });
    el.innerHTML = svg(icon) + text;
    return el;
  };
  const from = h('b'), to = h('b'), sum = h('p', { class: 'ed-pre-total' });
  const shade = h('u'), left = h('i', { 'data-k': 'a' }), right = h('i', { 'data-k': 'b' });
  const bar = h('div', { class: 'ed-pre-bar' }, Array.from({ length: 8 }, (_, k) => {
    const img = source.thumbs[Math.floor((clip.in + (clip.out - clip.in) * (k + .5) / 8) / source.step)];
    const el = h('s');
    if (img) el.style.backgroundImage = `url(${img})`;
    return el;
  }), shade, left, right);

  function draw() {
    left.style.left = pct(a); right.style.left = pct(b);
    right.hidden = to.hidden = mode === 'split';
    shade.hidden = mode === 'split';
    bar.dataset.mode = mode;
    shade.style.left = pct(a); shade.style.width = (b - a) / n * 100 + '%';
    shade.style.setProperty('--l', (a - lo) / n * bar.offsetWidth + 'px');
    shade.style.setProperty('--r', (hi - b) / n * bar.offsetWidth + 'px');
    from.textContent = fmt(secs(a)); to.textContent = fmt(secs(b));
    sum.textContent = `Total ${fmt(mode === 'trim' ? secs(b) - secs(a) : mode === 'cut' ? secs(hi) - (secs(b) - secs(a)) : secs(hi))}`;
  }
  /* mueve un tirador al límite f y muestra el cuadro que queda en ese borde */
  function set(k, f) {
    active = k;
    if (mode === 'split') a = Math.min(hi - 1, Math.max(lo, f));
    else if (k === 'a') a = Math.min(b - 1, Math.max(lo, f));
    else b = Math.max(a + 1, Math.min(hi, f));
    draw();
    /* el borde que se conserva: en Cortar es el de fuera del tramo que se quita */
    const shown = mode === 'split' ? a : k === 'a' ? (mode === 'cut' ? a - 1 : a) : (mode === 'cut' ? b : b - 1);
    preview(Math.max(lo, Math.min(hi - 1, shown)));
  }
  function choose(next) {
    mode = next;
    [a, b] = mode === 'trim' ? [lo, hi] : mode === 'cut' ? [lo + Math.round(n / 4), hi - Math.round(n / 4)] : [lo + Math.round(n / 2), hi];
    for (const t of tabs) t.setAttribute('aria-pressed', String(t.dataset.mode === mode));
    set('a', a);
  }
  const tabs = MODES.map(([key, text]) => h('button', { type: 'button', 'data-mode': key, onclick: () => choose(key) }, text));
  bar.addEventListener('pointerdown', e => {
    e.preventDefault();
    const box = bar.getBoundingClientRect(), at = x => lo + Math.round((x - box.left) / box.width * n);
    const k = e.target.dataset.k || (mode === 'split' || Math.abs(at(e.clientX) - a) <= Math.abs(at(e.clientX) - b) ? 'a' : 'b');
    const offset = e.target.dataset.k ? (k === 'a' ? a : b) - at(e.clientX) : 0;
    const move = ev => set(k, at(ev.clientX) + offset);
    const stop = () => { removeEventListener('pointermove', move); removeEventListener('pointerup', stop); removeEventListener('pointercancel', stop); };
    addEventListener('pointermove', move); addEventListener('pointerup', stop); addEventListener('pointercancel', stop);
    move(e);
  });
  const step = d => set(active, (active === 'a' ? a : b) + d);
  mount(sheet,
    h('div', { class: 'ed-pre-head' }, button('undo', 'Restablecer', () => choose(mode)), ...tabs,
      button('check', 'Aplicar', () => { const pick = [mode, a, b]; close(); apply(...pick); })),
    h('div', { class: 'ed-pre-times' }, from, to), bar, sum,
    h('div', { class: 'ed-pre-steps' }, button('prev', 'Fotograma anterior', () => step(-1), 'Fotograma ant.'), button('next', 'Fotograma siguiente', () => step(1), 'Fotograma sig.')));
  host.append(sheet);
  choose('trim');
}

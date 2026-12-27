/* Pantalla de recorte del segmento: marco con tercios, proporciones y medidas editables. */
import { h, mount } from '../../../shared/dom.js';
import { RATIOS, FULL, fit, drag, resize } from '../project/crop.js';
import { svg } from './icons.js';

/* frame: canvas con el cuadro ya orientado. apply(recorte | null) */
export function cropScreen(host, { frame, crop, detect, apply }) {
  const W = frame.width, H = frame.height;
  let rect = { ...(crop || FULL) }, ratio = 0;
  const box = h('div', { class: 'ed-crop-box' }, ['nw', 'n', 'ne', 'e', 'se', 's', 'sw', 'w'].map(k => h('i', { class: 'ed-crop-' + k, 'data-k': k })));
  const stage = h('div', { class: 'ed-crop-stage' }, frame, box);
  stage.style.aspectRatio = `${W} / ${H}`;
  stage.style.width = `min(100%, ${56 * W / H}vh)`;
  const field = (name, side) => h('input', { type: 'number', inputMode: 'numeric', min: 16, 'aria-label': name, onchange: e => {
    ratio = 0; rect = resize(rect, side ? 0 : +e.target.value, side ? +e.target.value : 0, W, H); draw(); chips(); } });
  const width = field('Ancho en píxeles', 0), height = field('Alto en píxeles', 1);
  const row = h('div', { class: 'ed-crop-ratios', role: 'group', 'aria-label': 'Proporción' });
  const draw = () => {
    for (const [css, v] of [['left', rect.x], ['top', rect.y], ['width', rect.w], ['height', rect.h]]) box.style[css] = v * 100 + '%';
    width.value = Math.round(rect.w * W); height.value = Math.round(rect.h * H);
  };
  const chips = () => mount(row, RATIOS.map(([text, value]) => h('button', { type: 'button', 'aria-pressed': String(ratio === value),
    onclick: () => { ratio = value; if (value) rect = fit(value, W, H); draw(); chips(); } }, text)));
  const note = h('p', { role: 'status' });
  const use = found => { rect = found; ratio = 0; draw(); chips(); };
  const whole = r => !r || (r.w > .995 && r.h > .995);
  let extra;
  const texts = h('button', { type: 'button', class: 'ed-crop-auto', hidden: true, onclick: () => { use(extra); texts.hidden = true; } }, 'Quitar también franjas con texto');
  const auto = h('button', { type: 'button', class: 'ed-crop-auto', onclick: async () => {
    auto.disabled = true; texts.hidden = true; note.textContent = 'Buscando los bordes…';
    try {
      const { box: found, more } = await detect() || {};
      if (!whole(found)) use(found);
      extra = more;
      texts.hidden = whole(more) || (more.w * more.h > (found?.w * found?.h || 1) - .01);
      note.textContent = whole(found) ? 'No encontré franjas lisas.' : 'Bordes quitados. Revisa y aplica.';
    } catch (e) { console.error(e); note.textContent = 'No pude revisar el video.'; }
    auto.disabled = false;
  } }, 'Quitar bordes');
  box.addEventListener('pointerdown', e => {
    e.preventDefault();
    const handle = e.target.dataset.k || 'move', from = rect, size = stage.getBoundingClientRect();
    box.setPointerCapture(e.pointerId);
    box.onpointermove = m => { rect = drag(from, handle, (m.clientX - e.clientX) / size.width, (m.clientY - e.clientY) / size.height, ratio, W, H); draw(); };
    box.onpointerup = box.onpointercancel = () => { box.onpointermove = null; };
  });
  const screen = h('section', { class: 'ed-out ed-crop', 'aria-label': 'Recortar' });
  const close = window.Visor.router.openLayer(() => screen.remove());
  const icon = (name, label, onclick) => { const b = h('button', { type: 'button', class: 'ed-icon', 'aria-label': label, onclick }); b.innerHTML = svg(name); return b; };
  screen.append(stage, note, auto, texts,
    h('div', { class: 'ed-crop-bar' }, icon('undo', 'Restablecer', () => { rect = { ...FULL }; ratio = 0; draw(); chips(); }),
      h('span', {}, width, '×', height),
      icon('check', 'Aplicar recorte', () => { close(); apply(rect.w > .999 && rect.h > .999 ? null : rect); })),
    row);
  host.append(screen);
  chips(); draw();
}

/* Bloques en cuadrados: tocar elige, arrastrar cambia el orden, «Borrar» quita el elegido. Se confirma al salir. */
import { h, mount } from '../../../shared/dom.js';
import { lengthOf } from '../timing/timeline.js';
import { move, remove } from '../project/clips.js';

export function orderScreen(host, { clips, selected, sourceOf, done }) {
  let list = clips, chosen = selected;
  const grid = h('div', { class: 'ed-order-grid' });
  const sheet = h('section', { class: 'ed-sheet', 'aria-label': 'Ordenar bloques' });
  const close = window.Visor.router.openLayer(() => { sheet.remove(); done(list, chosen); });
  const erase = h('button', { type: 'button', onclick: () => {
    const i = list.findIndex(c => c.id === chosen);
    list = remove(list, chosen); chosen = list[Math.min(i, list.length - 1)].id; draw();
  } }, 'Borrar');
  function draw() {
    erase.disabled = list.length < 2;
    mount(grid, list.map((c, i) => {
      const { thumbs, step } = sourceOf(c), img = thumbs[Math.floor(c.in / step)];
      const el = h('button', { type: 'button', 'data-id': c.id, 'aria-pressed': String(c.id === chosen), 'aria-label': `Bloque ${i + 1}` },
        h('b', {}, String(i + 1)), h('small', {}, lengthOf(c).toFixed(1) + ' s'));
      if (img) el.style.backgroundImage = `url(${img})`;
      el.addEventListener('pointerdown', e => grab(e, el, c.id));
      return el;
    }));
  }
  function grab(e, el, id) {
    e.preventDefault();
    const x = e.clientX, y = e.clientY;
    let moved = false;
    const moving = ev => {
      moved ||= Math.hypot(ev.clientX - x, ev.clientY - y) > 8;
      if (moved) { el.style.transform = `translate(${ev.clientX - x}px,${ev.clientY - y}px) scale(1.1)`; el.classList.add('held'); }
    };
    const stop = ev => {
      removeEventListener('pointermove', moving); removeEventListener('pointerup', stop); removeEventListener('pointercancel', stop);
      const over = moved && ev.type === 'pointerup' && document.elementsFromPoint(ev.clientX, ev.clientY)
        .find(t => t !== el && t.parentNode === grid);
      if (over) list = move(list, id, list.findIndex(c => c.id === +over.dataset.id));
      chosen = id; draw();
    };
    addEventListener('pointermove', moving); addEventListener('pointerup', stop); addEventListener('pointercancel', stop);
  }
  mount(sheet, h('p', {}, 'Arrastra para cambiar'), grid,
    h('div', { class: 'ed-out-row' }, erase, h('button', { type: 'button', class: 'main', onclick: () => close() }, 'Listo')));
  host.append(sheet);
  draw();
}

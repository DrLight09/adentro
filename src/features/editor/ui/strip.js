/* La tira: un bloque por segmento y solo las casillas que se ven. Desplazarse no reconstruye nada. */
import { h } from '../../../shared/dom.js';
import { lengthOf, speedOf } from '../timing/timeline.js';
import { TILE, visibleTiles } from '../timing/tiles.js';

export function createStrip(strip, track, sourceOf) {
  let blocks = [], pps = 0;
  function view() {
    const half = strip.clientWidth / 2, centre = strip.scrollLeft;
    let left = 0;
    for (const b of blocks) {
      const width = lengthOf(b.clip) * pps, { thumbs, step } = sourceOf(b.clip);
      for (const t of visibleTiles(width, centre - half - left - TILE, centre + half - left + TILE, pps)) {
        let tile = b.tiles.get(t.k);
        if (!tile) {
          tile = h('i', { class: 'ed-tile' });
          tile.style.left = t.x + 'px';
          b.tiles.set(t.k, tile); b.el.prepend(tile);
        }
        const src = thumbs[Math.floor((b.clip.in + t.at * speedOf(b.clip)) / step)];
        if (src && !tile.dataset.ready) { tile.style.backgroundImage = `url(${src})`; tile.dataset.ready = 1; }
      }
      left += width;
    }
  }
  /* make(clip) crea el bloque vacío con sus controles */
  function draw(clips, scale, make) {
    pps = scale;
    blocks = clips.map(clip => {
      const el = make(clip);
      el.style.width = lengthOf(clip) * pps + 'px';
      return { clip, el, tiles: new Map() };
    });
    track.replaceChildren(...blocks.map(b => b.el));
    view();
  }
  return { draw, view };
}

/* acercar y alejar con dos dedos; scale(factor) se llama una vez por cuadro de pantalla */
export function pinch(element, scale, signal) {
  let last = 0, factor = 1, frame = 0;
  const gap = e => Math.hypot(e.touches[0].clientX - e.touches[1].clientX, e.touches[0].clientY - e.touches[1].clientY);
  element.addEventListener('touchstart', e => { if (e.touches.length === 2) last = gap(e); }, { signal, passive: true });
  element.addEventListener('touchmove', e => {
    if (e.touches.length !== 2 || !last) return;
    e.preventDefault();
    const now = gap(e); factor *= now / last; last = now;
    frame ||= requestAnimationFrame(() => { frame = 0; scale(factor); factor = 1; });
  }, { signal, passive: false });
  element.addEventListener('touchend', () => { last = 0; }, { signal, passive: true });
}

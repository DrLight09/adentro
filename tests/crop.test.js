import test from 'node:test';
import assert from 'node:assert/strict';
import { fit, drag, resize, contentBox, union, FULL } from '../src/features/editor/project/crop.js';

const near = (a, b) => assert.ok(Math.abs(a - b) < 1e-9, `${a} != ${b}`);
test('una proporción fija cabe entera y mide lo que dice', () => {
  const r = fit(1, 1920, 1080);
  near(r.w * 1920, 1080); near(r.h, 1); near(r.x, (1 - r.w) / 2);
});
test('arrastrar con proporción la conserva y no se sale', () => {
  const r = drag(fit(1, 1000, 2000), 'se', 5, 5, 1, 1000, 2000);
  near(r.w * 1000, r.h * 2000);
  assert.ok(r.x + r.w <= 1 + 1e-9 && r.y + r.h <= 1 + 1e-9);
});
test('medidas escritas a mano', () => near(resize(FULL, 500, 0, 1000, 2000).w, .5));

/* cuadro 100×100 negro (con algo de ruido) y una imagen clara entre las filas dadas */
const bars = (from, to) => Uint8ClampedArray.from({ length: 40000 }, (_, i) => { const y = Math.floor(i / 400); return y >= from && y < to ? 120 : 9; });
test('quita las barras negras y no corta lo que alguna escena usa', () => {
  assert.deepEqual(contentBox(bars(20, 80), 100, 100), { x: 0, y: .2, w: 1, h: .6 });
  assert.equal(contentBox(bars(0, 0), 100, 100), null);
  near(union([contentBox(bars(20, 80), 100, 100), null, contentBox(bars(10, 50), 100, 100)]).h, .7);
});

import test from 'node:test';
import assert from 'node:assert/strict';
import { fit, drag, resize, contentBox, FULL } from '../src/features/editor/project/crop.js';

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

/* cuadro 100×100: franja de color `bar` alrededor de una imagen que cambia según t */
const frame = (t, [top, bottom, left, right], bar = 9, label = false) => Uint8ClampedArray.from({ length: 40000 }, (_, i) => {
  const p = i >> 2, x = p % 100, y = p / 100 | 0;
  if (label && y >= 5 && y < 9 && x >= 30 && x < 60) return 250;
  return y >= top && y < 100 - bottom && x >= left && x < 100 - right ? 60 + (x * 7 + y * 3 + t * 90) % 180 : bar;
});
const sides = [20, 10, 5, 15], box = { x: .05, y: .2, w: .8, h: .7 };
test('quita franjas en los cuatro lados, negras o de otro color', () => {
  for (const bar of [9, 40, 255]) assert.deepEqual(contentBox([frame(0, sides, bar), frame(1, sides, bar)], 100, 100), box);
  assert.equal(contentBox([frame(0, [100, 0, 0, 0])], 100, 100), null);
});
test('las franjas con texto quieto solo se quitan si se pide', () => {
  const frames = [0, 1].map(t => frame(t, sides, 9, true));
  assert.equal(contentBox(frames, 100, 100).y, .05);
  assert.deepEqual(contentBox(frames, 100, 100, { text: true }), box);
});

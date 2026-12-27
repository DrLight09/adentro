import test from 'node:test';
import assert from 'node:assert/strict';
import { boundsOf, boundAt } from '../src/features/editor/timing/frames.js';
import * as C from '../src/features/editor/project/clips.js';
import * as H from '../src/features/editor/project/history.js';

/* frecuencia variable: 6 cuadros */
const b = boundsOf([0, 0.033, 0.066, 0.2, 0.233, 0.3], 0.34);
const one = [C.fullClip('v', b)];

test('límite más cercano', () => {
  assert.equal(boundAt(b, -1), 0);
  assert.equal(boundAt(b, 0.19), 3);
  assert.equal(boundAt(b, 9), 6);
});
test('dividir no pierde ni repite cuadros', () => {
  const two = C.split(one, 1, 0.2, b);
  assert.deepEqual(two.map(c => C.framesIn(c, b)), [3, 3]);
  assert.equal(C.sharedFrames(two, 1, b), 0);
  assert.equal(C.split(one, 1, 0, b), one);
});
test('los extremos son independientes y se recupera lo recortado', () => {
  const two = C.split(one, 1, 0.2, b);
  const more = C.nudge(two, 1, 'out', 2, b);
  assert.equal(C.framesIn(more[0], b), 5);
  assert.equal(C.sharedFrames(more, 1, b), 2);
  assert.equal(more[1], two[1]);
  const cut = C.nudge(one, 1, 'in', 99, b);
  assert.equal(C.framesIn(cut[0], b), 1);
  assert.deepEqual(C.nudge(cut, 1, 'in', -99, b), one);
});
test('quitar, reordenar, deshacer y rehacer', () => {
  const two = C.split(one, 1, 0.2, b);
  assert.deepEqual(C.move(two, 2, 0).map(c => c.id), [2, 1]);
  assert.equal(C.remove(one, 1), one);
  let h = H.commit(H.start(one), two);
  h = H.commit(h, C.remove(h.now, 1));
  assert.equal(H.undo(h).now, two);
  assert.equal(H.redo(H.undo(h)).now, h.now);
  assert.equal(H.commit(h, h.now), h);
});

import { locate, startOf } from '../src/features/editor/timing/timeline.js';
test('posición en la tira', () => {
  const two = C.split(one, 1, 0.2, b);
  assert.deepEqual(locate(two, startOf(two, 1), () => b), { i: 1, frame: 3 });
  assert.deepEqual(locate(two, 99, () => b), { i: 1, frame: 5 });
  assert.deepEqual(locate(C.move(two, 2, 0), 0, () => b), { i: 0, frame: 3 });
});

import { runs, lengthOf } from '../src/features/editor/timing/timeline.js';
test('velocidad y tramos seguidos', () => {
  const two = C.split(one, 1, 0.2, b);
  assert.equal(runs(two).length, 1);
  const fast = [two[0], { ...two[1], speed: 2 }];
  assert.equal(runs(fast).length, 2);
  assert.equal(lengthOf(fast[1]), (0.34 - 0.2) / 2);
  assert.deepEqual(locate(fast, 0.2 + 0.051, () => b), { i: 1, frame: 5 });
});

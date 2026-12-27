import test from 'node:test';
import assert from 'node:assert/strict';
import { planJoin } from '../src/features/editor/project/join.js';

const video = (w, duration, size = 1e7) => ({ w, h: w, duration, file: { size } });

test('partes que se solapan: cabeza de una, lo común de la mejor y cola de la otra', () => {
  assert.deepEqual(planJoin(video(720, 100), video(1080, 100), -60),
    [{ which: 0, in: 0, out: 60 }, { which: 1, in: 0, out: 100 }]);
  assert.deepEqual(planJoin(video(1080, 100), video(720, 100), -60),
    [{ which: 0, in: 0, out: 100 }, { which: 1, in: 40, out: 100 }]);
});
test('una contenida en la otra: solo se cambia el tramo si mejora', () => {
  assert.deepEqual(planJoin(video(720, 100), video(1080, 20), -50),
    [{ which: 0, in: 0, out: 50 }, { which: 1, in: 0, out: 20 }, { which: 0, in: 70, out: 100 }]);
  assert.deepEqual(planJoin(video(1080, 100), video(720, 20), -50), [{ which: 0, in: 0, out: 100 }]);
});
test('sin tramo común no hay unión', () => assert.equal(planJoin(video(720, 10), video(720, 10), -30), null));

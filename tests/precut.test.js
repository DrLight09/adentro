import test from 'node:test';
import assert from 'node:assert/strict';
import { precut } from '../src/features/editor/project/clips.js';

test('corte previo: queda elegido el bloque de la derecha', () => {
  const bounds = [0, 1, 2, 3, 4], clips = [{ id: 1, input: 'a', in: 0, out: 4 }];
  const run = (mode, a, b) => { const r = precut(clips, 1, mode, a, b, bounds); return [r.clips.map(c => [c.in, c.out]), r.select]; };
  assert.deepEqual(run('trim', 1, 3), [[[1, 3]], 1]);
  assert.deepEqual(run('cut', 1, 3), [[[0, 1], [3, 4]], 2]);
  assert.deepEqual(run('cut', 0, 3), [[[3, 4]], 1]);
  assert.deepEqual(run('cut', 0, 4), [[[0, 4]], 1]);
  assert.deepEqual(run('split', 2, 4), [[[0, 2], [2, 4]], 2]);
});

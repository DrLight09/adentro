import test from 'node:test';
import assert from 'node:assert/strict';
import { apart } from '../src/features/editor/project/project.js';
import { outputSize } from '../src/features/editor/compose/paint.js';

test('cada bloque sale por separado con su propia proporción', () => {
  const clips = [{ id: 1, input: 'a' }, { id: 2, input: 'b' }];
  const size = { a: { width: 1080, height: 1920 }, b: { width: 848, height: 384 } };
  const parts = apart(clips, 'x-cortado.mp4');
  assert.deepEqual(parts.map(p => outputSize(p.clips, c => size[c.input], p.format)), [[1080, 1920], [848, 384]]);
  assert.equal(parts[1].name, 'x-cortado-bloque-2.mp4');
});

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { findDuplicates } from '../src/features/visor/analysis/duplicates.js';

const item = (name, gone) => ({ path: name, video: false, w: 1, h: 1, duration: 0, s: [], e: [],
  file: { name, size: 3, slice: () => ({ arrayBuffer: async () => { if (gone) throw new Error('ya no está'); return new Uint8Array([1, 2, 3]).buffer; } }) } });

test('un archivo que ya no se puede leer no tumba la búsqueda', async () => {
  const groups = await findDuplicates([item('a'), item('b', true), item('c')], {});
  assert.equal(groups.length, 1);
  assert.equal(groups[0].g.length, 2);
});

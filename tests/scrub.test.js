import test from 'node:test';
import assert from 'node:assert/strict';
import { createScrubber } from '../src/features/editor/preview/scrub.js';

test('avanzar y retroceder poco a poco no vuelve a decodificar', async () => {
  let decoded = 0, opened = 0, seen;
  const scrub = createScrubber(() => ({
    keyBefore: async t => Math.min(8, Math.floor(t / 4) * 4),
    async *frames(from) { opened++; for (let n = from * 10; n < 100; n++) { decoded++; yield { canvas: { width: 2, height: 2, n }, timestamp: n / 10, duration: .1 }; } },
  }), canvas => { seen = canvas.n; });
  const go = async t => { scrub.seek('a', t, {}); await new Promise(ok => setTimeout(ok, 5)); return seen; };
  assert.equal(await go(2.05), 20);
  assert.equal(await go(2.15), 21);
  assert.equal(await go(1.55), 15);
  assert.equal(await go(2.25), 22);
  assert.deepEqual([opened, decoded], [1, 23]);
  assert.equal(await go(8.55), 85);
  assert.equal(opened, 2);
  assert.equal(await go(50), 99);
});

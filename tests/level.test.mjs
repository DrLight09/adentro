import test from 'node:test';
import assert from 'node:assert';
import { fixLevel } from '../src/features/editor/media/level.js';
test('corrige un nivel H.264 imposible y respeta los válidos', () => {
  const out = fixLevel({ codec: 'avc1.640003', codedWidth: 718, codedHeight: 406, description: new Uint8Array([1,100,0,3,255,225,0,4,103,100,0,3]) });
  assert.equal(out.codec, 'avc1.640028');
  assert.equal(out.description[11], 0x28);
  assert.equal(fixLevel({ codec: 'avc1.64001f' }).codec, 'avc1.64001f');
});

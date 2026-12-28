import test from 'node:test';
import assert from 'node:assert';
import { createScrubber } from '../src/features/editor/preview/scrub.js';
import { contentBox } from '../src/features/editor/project/crop.js';
test('al arrastrar sin parar la vista previa sigue avanzando', async () => {
  let drawn = 0;
  const scrub = createScrubber(() => ({ keyBefore: async () => 0, frames: async function* () {
    for (let i = 0; i < 2000; i++) { await new Promise(r => setTimeout(r, 5)); yield { canvas: { width: 1, height: 1 }, timestamp: i / 30, duration: 1 / 30 }; }
  } }), () => drawn++);
  const source = {};
  for (let i = 1; i <= 50; i++) { scrub.seek(source, i * 0.05); await new Promise(r => setTimeout(r, 12)); }
  assert.ok(drawn >= 4, `solo ${drawn} dibujos`);
  scrub.stop();
});
test('recorta la franja negra y su orla, sin tocar una imagen oscura', () => {
  const W = 40, H = 60, make = row => { const d = new Uint8ClampedArray(W * H * 4); for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) d.fill(row(x, y), (y * W + x) * 4, (y * W + x) * 4 + 3); return d; };
  const img = (x, y) => 120 + (x * 7 + y * 13) % 90;
  const barred = make((x, y) => y < 8 ? 0 : y === 8 ? img(x, y) * .3 : img(x, y));
  assert.equal(Math.round(contentBox([barred], W, H).y * H), 9);
  const dark = make((x, y) => 10 + (x * 11 + y * 5) % 60);
  assert.equal(contentBox([dark], W, H).h, 1);
});

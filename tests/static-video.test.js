import test from 'node:test';
import assert from 'node:assert/strict';
import { worstBlock, envelopeGap, judgeFine } from '../src/features/visor/analysis/fine-math.js';
import { matchPair } from '../src/features/visor/analysis/match.js';

const frame = () => ({ v: Float64Array.from({ length: 256 }, (_, i) => (i % 7) - 3), n: Math.sqrt(1022), c: [1, 2, 3] });
const video = size => ({ video: true, duration: 358, w: 752, h: 848, file: { size }, e: [],
  s: [1, 2, 3, 4, 5].map(t => ({ t, f: frame() })) });

test('quietos e iguales van a la prueba fina, pesen lo que pesen', () => assert.equal(matchPair(video(1000), video(2000)).still, true));
test('quietos de distinta duración no', () => assert.equal(matchPair(video(1), { ...video(1), duration: 300 }), null));
test('oscuros sin firma también se revisan', () => assert.equal(matchPair({ ...video(1), s: [] }, { ...video(2), s: [] }).still, true));

const image = () => Float32Array.from({ length: 16384 }, (_, i) => (i * 7) % 200);
const level = { video: .95 };
test('ruido de recompresión pasa; un cambio en una zona no', () => {
  const a = image(), noisy = a.map((v, i) => v + (i % 2 ? 3 : -3) + 5), moved = a.map((v, i) => (i % 128 < 16 && i < 2048 ? v + 60 : v));
  assert.ok(worstBlock(a, noisy) < 7);
  assert.ok(worstBlock(a, moved) > 14);
});
test('misma imagen con otro sonido no es duplicado', () => {
  const gap = envelopeGap([.1, .5, .1, .4], [.5, .1, .4, .1]);
  assert.equal(judgeFine({ blocks: [1, 1], sound: gap, detail: true }, level), false);
  assert.equal(judgeFine({ blocks: [1, 1], sound: 0, detail: true }, level), true);
  assert.equal(judgeFine({ blocks: [1, 1], sound: 0, detail: false }, level), false);
});

test('sonido corrido unas décimas sigue siendo el mismo', () => {
  const a = Array.from({ length: 100 }, (_, i) => (Math.floor(i / 13) % 2 ? .5 : .05)), b = [...Array(9).fill(.05), ...a.slice(0, 91)];
  const options = { segment: 100, window: 5, maxLag: 15 };
  assert.ok(envelopeGap(a, b) > .15);
  assert.ok(envelopeGap(a, b, options) < .08);
});
test('solo Flexible, con el mismo sonido, tolera bordes distintos', () => {
  const found = { blocks: [18, 19, 5], sound: .03, detail: true, heard: true };
  assert.equal(judgeFine(found, { video: .84 }), true);
  assert.equal(judgeFine(found, { video: .9 }), false);
  assert.equal(judgeFine({ ...found, heard: false }, { video: .84 }), false);
});

test('correrse un píxel no es otra imagen', () => {
  const stripes = shift => Float32Array.from({ length: 16384 }, (_, i) => ((((i % 128) + shift) >> 3) & 1 ? 200 : 30));
  assert.ok(worstBlock(stripes(0), stripes(1)) < 10);   // el borde de la imagen no se puede alinear
});

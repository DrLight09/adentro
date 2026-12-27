import test from 'node:test';
import assert from 'node:assert/strict';
import { matchPair } from '../src/features/visor/analysis/match.js';

const frame = () => ({ v: Float64Array.from({ length: 256 }, (_, i) => (i % 7) - 3), n: Math.sqrt(1022), c: [1, 2, 3] });
const video = size => ({ video: true, duration: 358, w: 752, h: 848, file: { size }, e: [],
  s: [1, 2, 3, 4, 5].map(t => ({ t, f: frame() })) });

test('dos videos quietos e iguales son duplicados', () => assert.ok(matchPair(video(1000), video(1000))));
test('quietos con peso muy distinto no bastan', () => assert.equal(matchPair(video(1000), video(2000)), null));

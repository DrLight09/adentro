import test from 'node:test';
import assert from 'node:assert/strict';
import { findPlace } from '../src/features/visor/analysis/place.js';

const image = (w, h, f) => ({ w, h, d: Float64Array.from({ length: w * h }, (_, i) => f((i % w + .5) / w, (Math.floor(i / w) + .5) / h)) });
const scene = (u, v) => 128 + 60 * Math.sin(9 * u + 4 * v * v) + 50 * Math.sin(13 * v - 5 * u * u);

test('encuentra dónde va un recorte', () => {
  const r = findPlace(image(96, 128, scene), image(120, 100, (u, v) => scene(.2 + u * .6, .3 + v * .375)));
  for (const [k, v] of Object.entries({ x: .2, y: .3, w: .6, h: .375 })) assert.ok(Math.abs(r[k] - v) < .03, k + ' ' + r[k]);
});

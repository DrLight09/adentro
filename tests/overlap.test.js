import { test } from 'node:test';
import assert from 'node:assert/strict';
import { findShared } from '../src/features/visor/analysis/overlap.js';
import { signatureOfPixels } from '../src/features/visor/analysis/signature.js';

let seed = 1;
const rnd = () => (seed = seed * 16807 % 2147483647) / 2147483647;
const frame = () => signatureOfPixels(Uint8ClampedArray.from({ length: 1024 }, () => rnd() * 255));
const movie = Array.from({ length: 450 }, frame);

test('encuentra el final de uno repetido al inicio del otro', () => {
  const found = findShared(movie.slice(0, 250), movie.slice(180), 2);
  assert.deepEqual([found.a, found.b, found.length], [360, 0, 138]);
});
test('dos videos distintos no comparten nada', () => assert.equal(findShared(movie.slice(0, 100), movie.slice(200, 300), 2), null));
test('una imagen quieta no cuenta como tramo repetido', () => assert.equal(findShared(Array(50).fill(movie[0]), Array(50).fill(movie[0]), 2), null));

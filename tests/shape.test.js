import { test } from 'node:test';
import assert from 'node:assert/strict';
import { matchPair, LEVELS } from '../src/features/visor/analysis/match.js';
import { signatureOfPixels, flip } from '../src/features/visor/analysis/signature.js';

let seed = 3;
const rnd = () => (seed = seed * 16807 % 2147483647) / 2147483647;
const sig = () => signatureOfPixels(Uint8ClampedArray.from({ length: 1024 }, () => rnd() * 255));
const shot = sig(), other = sig();
const photo = (f, w = 1600, h = 900) => ({ video: false, w, h, duration: 0, s: [{ t: 0, f }], e: [] });

test('reconoce la copia en espejo y la marca', () => assert.equal(matchPair(photo(shot), photo(flip(shot)), LEVELS.loose).mirrored, true));
test('la copia normal no sale como volteada', () => assert.equal(matchPair(photo(shot), photo(shot), LEVELS.strict).mirrored, undefined));
test('reconoce una copia estirada', () => assert.ok(matchPair(photo(shot), photo(shot, 1920, 900), LEVELS.strict)));
test('no junta formas muy distintas', () => assert.equal(matchPair(photo(shot), photo(shot, 900, 1600), LEVELS.loose), null));
test('dos imágenes distintas siguen sin coincidir, ni en espejo', () => assert.equal(matchPair(photo(shot), photo(other), LEVELS.loose), null));

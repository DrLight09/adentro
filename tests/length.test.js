import { test } from 'node:test';
import assert from 'node:assert/strict';
import { best, lostContent } from '../src/features/visor/analysis/rank.js';

const item = (name, duration, w) => ({ video: true, duration, w, h: w, file: { name, size: 100, lastModified: 0 } });
const long = item('largo', 60, 480), sharp = item('nitido', 40, 1080), twin = item('otro', 60.4, 1080);

test('sugiere el más largo aunque tenga menos calidad', () => assert.equal(best([sharp, long]), long));
test('con la misma duración decide la calidad', () => assert.equal(best([long, twin]), twin));
test('avisa si se quita el más largo', () => assert.equal(lostContent([{ g: [long, sharp] }], new Set([long]))[0].extra, 20));
test('no avisa si queda otro igual de largo', () => assert.equal(lostContent([{ g: [long, sharp, twin] }], new Set([long, sharp])).length, 0));
test('no avisa al quitar el corto', () => assert.equal(lostContent([{ g: [long, sharp] }], new Set([sharp])).length, 0));

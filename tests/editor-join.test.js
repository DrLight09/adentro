import test from 'node:test';
import assert from 'node:assert/strict';
import { boundsOf } from '../src/features/editor/timing/frames.js';
import * as C from '../src/features/editor/project/clips.js';
import * as P from '../src/features/editor/project/project.js';
import { locate, runs } from '../src/features/editor/timing/timeline.js';
import { outputSize, limitSize } from '../src/features/editor/compose/paint.js';
import { toLayout, resample, span } from '../src/features/editor/audio/mix.js';

const bounds = { s1: boundsOf([0, 0.1, 0.2], 0.3), s2: boundsOf([0, 0.5], 1) };
const boundsFor = c => bounds[c.input];
const two = C.add([C.fullClip('s1', bounds.s1)], C.fullClip('s2', bounds.s2));
const file = (name, size, lastModified) => ({ name, size, lastModified });

test('añadir pone id nuevo y respeta la posición', () => {
  assert.deepEqual(two.map(c => [c.id, c.input]), [[1, 's1'], [2, 's2']]);
  assert.deepEqual(C.add(two, two[1], 1).map(c => c.id), [1, 3, 2]);
});
test('cada segmento usa los cuadros de su video', () => {
  assert.deepEqual(locate(two, 0.3 + 0.6, boundsFor), { i: 1, frame: 1 });
  assert.equal(C.split(two, 2, 0.5, bounds.s2).length, 3);
});
test('dos videos distintos nunca se leen de corrido', () => {
  const joined = [{ input: 's1', in: 0, out: 1 }, { input: 's2', in: 1, out: 2 }];
  assert.equal(runs(joined).length, 2);
});
test('el montaje guardado vuelve, y solo con las fuentes que usa', () => {
  const refs = [P.refOf('s1', file('a', 1, 1)), P.refOf('s2', file('b', 2, 2)), P.refOf('s3', file('c', 3, 3))];
  const saved = P.save({ format: { ratio: 1, fill: true }, clips: two }, refs);
  assert.deepEqual(saved.sources.map(s => s.id), ['s1', 's2']);
  assert.deepEqual(P.load(JSON.parse(JSON.stringify(saved))).clips, two);
  assert.equal(P.newSourceId(['s1', 's3']), 's4');
});
test('lo guardado por la versión anterior se conserva', () => {
  const old = P.load([{ id: 1, input: 'v', in: 0, out: 1, ratio: 1, fill: true }], file('a', 1, 1));
  assert.deepEqual(old.format, { ratio: 1, fill: true });
  assert.deepEqual(old.clips, [{ id: 1, input: 's1', in: 0, out: 1 }]);
  assert.equal(P.load({ v: 2, sources: [], clips: two }), null);
});
test('reconocer un video aunque cambie el nombre o la fecha, nunca el tamaño', () => {
  const ref = P.refOf('s1', file('a.mp4', 10, 5));
  assert.ok(P.findFile(ref, [file('1000.mp4', 10, 5)]));
  assert.ok(P.findFile(ref, [file('a.mp4', 10, 9)]));
  assert.equal(P.findFile(ref, [file('a.mp4', 11, 5)]), null);
});
test('tamaño de salida con videos distintos', () => {
  const sizes = { s1: { width: 720, height: 1280 }, s2: { width: 1920, height: 1080 } };
  const sizeFor = c => sizes[c.input];
  assert.deepEqual(outputSize(two.slice(0, 1), sizeFor, P.FORMAT), [720, 1280]);
  assert.deepEqual(outputSize(two, sizeFor, P.FORMAT), [1080, 1920]);
  assert.deepEqual(outputSize(two, sizeFor, { ratio: 1 }), [1920, 1920]);
  assert.deepEqual(limitSize([3840, 2160], 1920), [1920, 1080]);
});
test('audio: canales, frecuencia y huecos', () => {
  const one = new Float32Array([0, 1]);
  assert.equal(toLayout([one], 2)[1], one);
  assert.deepEqual([...toLayout([one, new Float32Array([1, 1])], 1)[0]], [0.5, 1]);
  const surround = Array.from({ length: 6 }, (_, i) => new Float32Array([i === 2 ? 1 : 0]));
  assert.ok(toLayout(surround, 2)[0][0] > 0.2);
  assert.deepEqual([...resample(one, 0, 0.5, 3)], [0, 0.5, 1]);
  assert.deepEqual(span({ start: 100, end: 200, written: 100 }, -0.5, 1, 1, 100), [100, 150]);
  assert.deepEqual(span({ start: 100, end: 200, written: 150 }, 0.75, 1, 1, 100), [175, 200]);
});
test('quitar los videos que faltan también quita su referencia', () => {
  const saved = P.save({ format: P.FORMAT, clips: two }, [P.refOf('s1', file('a', 1, 1)), P.refOf('s2', file('b', 2, 2))]);
  const left = P.without(saved, ['s2']);
  assert.deepEqual([left.sources.map(s => s.id), left.clips.map(c => c.input)], [['s1'], ['s1']]);
  assert.equal(P.without(saved, ['s1', 's2']), null);
});

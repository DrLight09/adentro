import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createPlayer } from '../src/features/visor/compare/player.js';

test('dos puntos de la barra dentro del mismo cuadro dan el mismo instante', () => {
  const times = Array.from({ length: 300 }, (_, i) => i / 30), item = { timed: true, video: true, duration: 10 };
  const player = createPlayer([item], [{ error: true }], () => {}, [0], { frames: [times] });
  player.seek(1.001); const a = player.time;
  player.seek(1.030); assert.equal(player.time, a);
  player.seek(1.040); assert.notEqual(player.time, a);
});

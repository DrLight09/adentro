import test from 'node:test';
import assert from 'node:assert/strict';
import { TILE, visibleTiles } from '../src/features/editor/timing/tiles.js';

test('una hora de video no crea más casillas que las que se ven', () => assert.ok(visibleTiles(3600 * 26, 5000, 5400, 26).length <= 9));
test('ancho fijo: el zoom cambia el tiempo de cada casilla', () => {
  assert.equal(visibleTiles(1000, 0, TILE * 2, 26)[1].at, 3);
  assert.equal(visibleTiles(1000, 0, TILE * 2, 52)[1].at, 1.5);
});

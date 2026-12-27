import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

/* la app llama run(archivos, contexto): el contexto no puede colarse como plan de unión */
test('la acción «Editar video» solo pasa los archivos', () =>
  assert.match(readFileSync(new URL('../src/features/editor/ui/editor.js', import.meta.url), 'utf8'), /run: files => run\(files\)/));

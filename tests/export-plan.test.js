import test from 'node:test';
import assert from 'node:assert/strict';
import { exportPlan } from '../src/features/editor/export/quality.js';

const sources = new Map([['s1', { width: 1920, height: 1080, end: 100, file: { size: 50e6 } }]]);
const project = { clips: [{ input: 's1', in: 0, out: 50 }], format: { ratio: 0 } };
test('igual al original conserva tamaño y bitrate', () => {
  const p = exportPlan(sources, project);
  assert.deepEqual([p.width, p.height, p.videoBitrate], [1920, 1080, 3872000]);
});
test('720p y liviana pesan menos, y nunca se amplía', () => {
  const p = exportPlan(sources, project, { side: 720, level: .35 });
  assert.deepEqual([p.width, p.height], [1280, 720]);
  assert.ok(p.bytes < exportPlan(sources, project).bytes / 3);
  assert.equal(exportPlan(sources, project, { side: 2160 }).width, 1920);
});

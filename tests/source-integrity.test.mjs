import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile, access } from 'node:fs/promises';
import path from 'node:path';
import vm from 'node:vm';

const root = new URL('../', import.meta.url);
const webRoot = new URL('../www/', import.meta.url);
const html = await readFile(new URL('../www/index.html', import.meta.url), 'utf8');

test('all inline application scripts in index.html parse as JavaScript', () => {
  const blocks = [...html.matchAll(/<script\\b([^>]*)>([\\s\\S]*?)<\\/script\\s*>/gi)];
  assert.ok(blocks.length >= 3, 'expected inline application scripts');
  let checked = 0;
  for (const [, attributes, body] of blocks) {
    if (/\\bsrc\\s*=/.test(attributes) || !body.trim()) continue;
    if (/\\btype\\s*=\\s*["'](?:application\\/json|importmap)["']/i.test(attributes)) continue;
    new vm.Script(body, { filename: 'www/index.html:inline-script' });
    checked++;
  }
  assert.ok(checked >= 3, 'expected to validate the inline application scripts');
});

test('local script assets referenced by index.html exist', async () => {
  const blocks = [...html.matchAll(/<script\\b([^>]*)>/gi)];
  const refs = [];
  for (const [, attrs] of blocks) {
    const m = /\\bsrc\\s*=\\s*["']([^"']+)["']/i.exec(attrs);
    if (!m || /^(?:[a-z]+:|\\/\\/|data:)/i.test(m[1])) continue;
    refs.push(m[1].split(/[?#]/)[0]);
  }
  assert.ok(refs.length >= 3);
  for (const ref of refs) await access(new URL(ref, webRoot));
});

test('bundled PDF and font JavaScript files parse', async () => {
  for (const file of ['lib/jsafa-pdf.umd.js', 'Fonts/Vazirmatn-Regular.js', 'Fonts/Vazirmatn-Bold.js']) {
    const source = await readFile(new URL(file, webRoot), 'utf8');
    new vm.Script(source, { filename: path.join('www', file) });
  }
});

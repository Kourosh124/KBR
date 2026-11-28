import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import vm from 'node:vm';

const source = await readFile(new URL('../www/rechnung-folder-bridge.js', import.meta.url), 'utf8');
const files = new Map();
const encode = value => Buffer.from(value).toString('base64');
const decode = value => Buffer.from(value, 'base64');
const native = {
  async pickFolder() { return { treeId: 'tree-1', name: 'Documents' }; },
  async hasFolder() { return { granted: true }; },
  async listChildren({ path = '' }) {
    const prefix = path ? path + '/' : '';
    const names = new Set();
    for (const key of files.keys()) {
      if (!key.startsWith(prefix)) continue;
      const rest = key.slice(prefix.length);
      if (rest) names.add(rest.split('/')[0]);
    }
    return { entries: [...names].map(name => ({ name, kind: [...files.keys()].some(k => k.startsWith(prefix + name + '/')) ? 'directory' : 'file' })) };
  },
  async readFile({ path }) {
    if (!files.has(path)) { const e = new Error('Missing'); e.code = 'NOT_FOUND'; throw e; }
    return { data: encode(files.get(path)), mimeType: 'application/octet-stream' };
  },
  async writeFile({ path, data }) { files.set(path, decode(data)); return { written: decode(data).length }; },
  async createDirectory() { return { created: true }; },
  async deleteEntry({ path }) { files.delete(path); return { deleted: true }; }
};
const window = { Capacitor: { Plugins: { RechnungFolder: native } } };
vm.runInNewContext(source, {
  window, DOMException, TypeError, Blob, Uint8Array, ArrayBuffer, TextEncoder,
  btoa: value => Buffer.from(value, 'binary').toString('base64'),
  atob: value => Buffer.from(value, 'base64').toString('binary')
});

test('native directory picker returns a usable directory handle', async () => {
  const dir = await window.showDirectoryPicker();
  assert.equal(dir.name, 'Documents');
  assert.equal(dir.kind, 'directory');
});

test('writable stream preserves existing bytes and supports seek/truncate', async () => {
  files.set('report.txt', Buffer.from('abcdef'));
  const dir = await window.showDirectoryPicker();
  const file = await dir.getFileHandle('report.txt');
  const stream = await file.createWritable();
  await stream.seek(2);
  await stream.write('XY');
  await stream.truncate(5);
  await stream.close();
  assert.equal(files.get('report.txt').toString(), 'abXYe');
  await assert.rejects(() => stream.write('z'), TypeError);
});

test('positioned writes reject missing or invalid positions', async () => {
  files.set('position.txt', Buffer.from('abc'));
  const dir = await window.showDirectoryPicker();
  const stream = await (await dir.getFileHandle('position.txt')).createWritable();
  await assert.rejects(() => stream.write({ type: 'write', data: 'x' }), TypeError);
  await assert.rejects(() => stream.write({ type: 'write', position: -1, data: 'x' }), TypeError);
});

test('directory and file handle names must be a single safe path segment', async () => {
  const dir = await window.showDirectoryPicker();
  await assert.rejects(() => dir.getFileHandle('../escape', { create: true }), TypeError);
  await assert.rejects(() => dir.getDirectoryHandle('a/b', { create: true }), TypeError);
  await assert.rejects(() => dir.removeEntry(''), TypeError);
});

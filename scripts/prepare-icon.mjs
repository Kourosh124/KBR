import { copyFile, mkdir } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const source = path.join(root, 'www', 'icon.png');
const assets = path.join(root, 'assets');
await mkdir(assets, { recursive: true });
await copyFile(source, path.join(assets, 'icon.png'));
console.log('Prepared assets/icon.png from www/icon.png for Android launcher icon generation.');

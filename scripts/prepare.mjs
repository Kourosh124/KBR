import { readFile, writeFile } from 'node:fs/promises';

const htmlFile = new URL('../www/index.html', import.meta.url);
let html = await readFile(htmlFile, 'utf8');

function replaceExactlyOnce(source, needle, replacement, description) {
  const first = source.indexOf(needle);
  if (first < 0 || source.indexOf(needle, first + needle.length) >= 0) {
    throw new Error(`Expected exactly one ${description} anchor in www/index.html`);
  }
  return source.slice(0, first) + replacement + source.slice(first + needle.length);
}

if (!html.includes('<script src="capacitor.js"></script>')) {
  html = replaceExactlyOnce(html, '</head>', '<script src="capacitor.js"></script>\n</head>', 'head closing tag');
}
if (!html.includes('<script src="rechnung-folder-bridge.js"></script>')) {
  html = replaceExactlyOnce(html, '</head>', '<script src="rechnung-folder-bridge.js"></script>\n</head>', 'head closing tag');
}

const nativeHandlePatch = [
  [
    'const key = id => "mirror:" + id;',
    `const key = id => "mirror:" + id;
      const isNativeHandle = h => !!(h && h.__rechnungNativeFolder && typeof h._serialize === "function");
      const restoreHandle = saved => saved && (saved.__rechnungNativeFolderHandle || saved.__rechnungNativeFolder) && typeof window.__rechnungNativeFolderHandle === "function" ? window.__rechnungNativeFolderHandle(saved.treeId || saved.id, saved.name) : saved;
`,
    'folder metadata key'
  ],
  [
    'await idb.meta.set(key(id), h);',
    'await idb.meta.set(key(id), isNativeHandle(h) ? h._serialize() : h);',
    'folder handle persistence'
  ],
  [
    'const h = await idb.meta.get(key(id)).catch(() => null);',
    'const h = restoreHandle(await idb.meta.get(key(id)).catch(() => null));',
    'active folder handle restore'
  ],
  [
    'const h = await idb.meta.get(key(ptr.id)).catch(() => null);',
    'const h = restoreHandle(await idb.meta.get(key(ptr.id)).catch(() => null));',
    'last folder pointer restore'
  ]
];

if (!html.includes('const isNativeHandle =')) {
  for (const [needle, replacement, description] of nativeHandlePatch) {
    html = replaceExactlyOnce(html, needle, replacement, description);
  }
} else {
  const required = [
    'const restoreHandle = saved =>',
    'isNativeHandle(h) ? h._serialize() : h',
    'restoreHandle(await idb.meta.get(key(id)).catch(() => null))',
    'restoreHandle(await idb.meta.get(key(ptr.id)).catch(() => null))'
  ];
  for (const marker of required) {
    if (!html.includes(marker)) throw new Error(`Incomplete native folder patch: ${marker}`);
  }
}

await writeFile(htmlFile, html);
console.log('Rechnung HTML and native SAF bridge prepared.');

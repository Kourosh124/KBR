import { readFile, writeFile } from 'node:fs/promises';
const f=new URL('../www/index.html',import.meta.url);
let h=await readFile(f,'utf8');
if(!h.includes('rechnung-folder-bridge.js')){
 h=h.replace('</head>','<script src="capacitor.js"></script>\n<script src="rechnung-folder-bridge.js"></script>\n</head>');
}
if(!h.includes('const isNativeHandle =')){
 h=h.replace('const key = id => "mirror:" + id;',`const key = id => "mirror:" + id;
      const isNativeHandle = h => !!(h && h.__rechnungNativeFolder && typeof h._serialize === "function");
      const restoreHandle = saved => saved && saved.__rechnungNativeFolder && window.__rechnungNativeFolderHandle ? window.__rechnungNativeFolderHandle(saved.treeId, saved.name) : saved;
`);
 h=h.replace('await idb.meta.set(key(id), h);','await idb.meta.set(key(id), isNativeHandle(h) ? h._serialize() : h);');
 h=h.replace('const h = saved;','const h = restoreHandle(saved);');
}
await writeFile(f,h);
console.log('Rechnung HTML and native SAF bridge prepared.');

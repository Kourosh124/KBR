import { copyFile, mkdir, readFile, readdir, rm, writeFile } from 'node:fs/promises';
import path from 'node:path';
const root=process.cwd(), android=path.join(root,'android');
const javaRoot=path.join(android,'app/src/main/java'), pkg=path.join(javaRoot,'com/rechnung/mobile');
await mkdir(pkg,{recursive:true});
for(const f of ['MainActivity.kt','RechnungFolderPlugin.kt']) await copyFile(path.join(root,'android-native/src/main/java/com/rechnung/mobile',f),path.join(pkg,f));
async function clean(dir){for(const e of await readdir(dir,{withFileTypes:true})){const p=path.join(dir,e.name);if(e.isDirectory())await clean(p);else if(e.name==='MainActivity.java')await rm(p);}}
await clean(javaRoot);
const rootGradle=path.join(android,'build.gradle');
let rg=await readFile(rootGradle,'utf8');
if(!rg.includes('kotlin-gradle-plugin')){
  if(/dependencies\s*\{/.test(rg)) rg=rg.replace(/dependencies\s*\{/,m=>m+"\n        classpath 'org.jetbrains.kotlin:kotlin-gradle-plugin:2.0.21'");
  else throw new Error('Root Gradle dependencies block not found');
}
await writeFile(rootGradle,rg);
const appGradle=path.join(android,'app/build.gradle');
let ag=await readFile(appGradle,'utf8');
if(!ag.includes('org.jetbrains.kotlin.android')){
  const i=ag.search(/android\s*\{/);
  if(i<0) throw new Error('Android Gradle block not found');
  ag=ag.slice(0,i)+"apply plugin: 'org.jetbrains.kotlin.android'\n"+ag.slice(i);
}
if(!ag.includes('kotlinOptions')) ag=ag.replace(/android\s*\{/,m=>m+"\n    kotlinOptions { jvmTarget = '21' }");
if(!ag.includes('compileOptions')) ag=ag.replace(/android\s*\{/,m=>m+"\n    compileOptions { sourceCompatibility JavaVersion.VERSION_21; targetCompatibility JavaVersion.VERSION_21 }");
await writeFile(appGradle,ag);
console.log('Kotlin SAF plugin installed.');

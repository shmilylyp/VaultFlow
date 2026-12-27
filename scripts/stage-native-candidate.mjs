import { existsSync, mkdirSync, readdirSync, copyFileSync, statSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
const platform = process.env.PLATFORM;
const arch = process.env.ARCHITECTURE;
if (!['windows-x64', 'windows-arm64', 'macos-arm64', 'macos-x64'].includes(platform)) throw new Error('平台无效');
const version = JSON.parse(readFileSync('apps/desktop/src-tauri/tauri.conf.json', 'utf8')).version;
function walk(dir) {
  if (!existsSync(dir)) return [];
  return readdirSync(dir, { withFileTypes: true }).flatMap(e => {
    const p = join(dir, e.name);
    return e.isDirectory() ? (e.name.endsWith('.app') ? [] : walk(p)) : [p];
  });
}
const files = walk('apps/desktop/src-tauri/target');
const archive = files.filter(p => /[/\\]bundle[/\\]/.test(p) &&
  (platform.startsWith('windows-') ? /-setup\.exe$/ : /\.app\.tar\.gz$/).test(p));
if (archive.length !== 1) throw new Error('更新归档数量不正确：' + archive.length);
const source = archive[0];
const sig = source + '.sig';
if (!existsSync(sig) || !statSync(sig).size || !readFileSync(sig, 'utf8').trim()) throw new Error('缺少实际构建生成的更新签名');
mkdirSync('candidate', { recursive: true });
const suffix = platform.startsWith('windows-') ? '-setup.exe' : '.app.tar.gz';
const name = join('candidate', `VaultFlow_${version}_${arch}${suffix}`);
copyFileSync(source, name);
copyFileSync(sig, name + '.sig');
if (!platform.startsWith('windows-')) {
  const dmg = files.filter(p => /[/\\]bundle[/\\]/.test(p) && /\.dmg$/.test(p));
  if (dmg.length !== 1) throw new Error('macOS DMG 数量不正确：' + dmg.length);
  copyFileSync(dmg[0], join('candidate', `VaultFlow_${version}_${arch}.dmg`));
}
console.log('已验证构建产物及非空签名：' + name);

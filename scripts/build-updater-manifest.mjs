import { readFileSync, readdirSync, statSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
const [dir, tag, mode = 'base'] = process.argv.slice(2);
if (!dir || !/^v\d+\.\d+\.\d+$/.test(tag || '') || !['base', 'all'].includes(mode)) throw new Error('需要产物目录、版本标签及有效平台模式');
const files = readdirSync(dir);
const version = tag.slice(1);
const configured = process.env.VAULTFLOW_UPDATE_BASE_URL?.trim().replace(/\/$/, '');
const base = configured ? configured + '/' + tag : `https://github.com/${process.env.GITHUB_REPOSITORY}/releases/download/${tag}`;
const platforms = {};
const targets = [
  ['windows-x86_64', `VaultFlow_${version}_x64-setup.exe`],
  ['darwin-aarch64', `VaultFlow_${version}_aarch64.app.tar.gz`],
  ['darwin-x86_64', `VaultFlow_${version}_x64.app.tar.gz`],
];
if (mode === 'all') {
  targets.push(
    ['windows-aarch64', `VaultFlow_${version}_arm64-setup.exe`],
    ['linux-x86_64-appimage', `VaultFlow_${version}_x64.AppImage`],
    ['linux-x86_64-deb', `VaultFlow_${version}_amd64.deb`],
    ['linux-aarch64-appimage', `VaultFlow_${version}_arm64.AppImage`],
    ['linux-aarch64-deb', `VaultFlow_${version}_arm64.deb`],
  );
}
for (const [platform, name] of targets) {
  if (!files.includes(name) || !statSync(join(dir, name)).size || !files.includes(name + '.sig')) {
    throw new Error('缺少平台签名更新归档：' + platform);
  }
  const signature = readFileSync(join(dir, name + '.sig'), 'utf8').trim();
  if (!signature) throw new Error('签名为空：' + platform);
  platforms[platform] = { signature, url: base + '/' + encodeURIComponent(name) };
}
platforms['windows-x86_64-nsis'] = platforms['windows-x86_64'];
if (mode === 'all') {
  platforms['windows-aarch64-nsis'] = platforms['windows-aarch64'];
  platforms['linux-x86_64'] = platforms['linux-x86_64-appimage'];
  platforms['linux-aarch64'] = platforms['linux-aarch64-appimage'];
}
writeFileSync(join(dir, 'latest.json'), JSON.stringify({ version, pub_date: new Date().toISOString(), platforms }, null, 2) + '\n');

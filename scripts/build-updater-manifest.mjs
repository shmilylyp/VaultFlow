import { readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
const [dir, tag] = process.argv.slice(2);
if (!dir || !/^v\d+\.\d+\.\d+$/.test(tag || '')) throw new Error('需要产物目录及版本标签');
const files = readdirSync(dir);
const version = tag.slice(1);
const configured = process.env.VAULTFLOW_UPDATE_BASE_URL?.trim().replace(/\/$/, '');
const base = configured ? configured + '/' + tag : `https://github.com/${process.env.GITHUB_REPOSITORY}/releases/download/${tag}`;
const platforms = {};
for (const [platform, match] of [
  ['windows-x86_64', /_x64-setup\.exe$/],
  ['darwin-aarch64', /(?:aarch64|arm64).*\.app\.tar\.gz$/i],
  ['darwin-x86_64', /(?:x86_64|x64|x86-64).*\.app\.tar\.gz$/i],
]) {
  const name = files.find((name) => match.test(name) && files.includes(name + '.sig'));
  if (!name) throw new Error('缺少平台签名更新归档：' + platform);
  platforms[platform] = { signature: readFileSync(join(dir, name + '.sig'), 'utf8').trim(), url: base + '/' + encodeURIComponent(name) };
}
platforms['windows-x86_64-nsis'] = platforms['windows-x86_64'];
writeFileSync(join(dir, 'latest.json'), JSON.stringify({ version, pub_date: new Date().toISOString(), platforms }, null, 2) + '\n');

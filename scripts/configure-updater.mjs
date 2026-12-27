import { readFileSync, writeFileSync, appendFileSync } from 'node:fs';
const base = process.env.VAULTFLOW_UPDATE_BASE_URL?.trim().replace(/\/$/, '');
if (base) {
  const url = new URL(base);
  if (url.protocol !== 'https:' || url.username || url.password || url.search || url.hash) throw new Error('更新源必须是无认证 HTTPS 地址');
}
const path = 'apps/desktop/src-tauri/tauri.conf.json';
const conf = JSON.parse(readFileSync(path, 'utf8'));
const releaseTag = process.env.VAULTFLOW_RELEASE_TAG || (process.env.GITHUB_REF_TYPE === 'tag' ? process.env.GITHUB_REF_NAME : undefined);
if (releaseTag && releaseTag !== 'v' + conf.version) throw new Error('发布标签与应用版本不一致');
if (base) conf.plugins.updater.endpoints = [base + '/latest.json'];
writeFileSync(path, JSON.stringify(conf, null, 2) + '\n');
if (base && process.env.GITHUB_ENV) appendFileSync(process.env.GITHUB_ENV, 'VITE_UPDATE_MANIFEST_URL=' + base + '/latest.json\n');

import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { setTimeout as delay } from 'node:timers/promises';

const [directory, tag, endpoint] = process.argv.slice(2);
const expected = JSON.parse(readFileSync(join(directory, 'latest.json'), 'utf8'));
if (!endpoint || expected.version !== tag.slice(1)) throw new Error('更新清单版本与发布标签不一致');

async function download(url) {
  for (let attempt = 0; attempt < 6; attempt++) {
    try {
      const response = await fetch(url, { signal: AbortSignal.timeout(120_000) });
      if (response.ok) return Buffer.from(await response.arrayBuffer());
      throw new Error('HTTP ' + response.status);
    } catch (error) {
      if (attempt === 5) throw error;
      await delay(5000);
    }
  }
}

let actual;
for (let attempt = 0; attempt < 6; attempt++) {
  actual = JSON.parse((await download(endpoint)).toString('utf8'));
  if (actual.version === expected.version) break;
  if (attempt === 5) throw new Error('公开清单版本不一致');
  await delay(5000);
}
const digest = data => createHash('sha256').update(data).digest('hex');
const verifiedDownloads = new Map();
for (const [platform, entry] of Object.entries(expected.platforms)) {
  const remote = actual.platforms?.[platform];
  if (remote?.signature !== entry.signature || remote?.url !== entry.url) throw new Error('平台更新清单不一致：' + platform);
  const name = decodeURIComponent(new URL(entry.url).pathname.split('/').at(-1));
  if (!verifiedDownloads.has(entry.url)) verifiedDownloads.set(entry.url, digest(await download(entry.url)));
  if (verifiedDownloads.get(entry.url) !== digest(readFileSync(join(directory, name)))) throw new Error('公开产物内容不一致：' + platform);
  console.log('公开更新包校验通过：' + platform);
}

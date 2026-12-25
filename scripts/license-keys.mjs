/** 后台兑换码管理 CLI：配合面包多 / 爱发电 / Gumroad 发码。
 * 用法：
 *   VF_API=http://localhost:8090 VF_TOKEN=<admin-jwt> node scripts/license-keys.mjs generate 50 --batch 面包多-2026
 *   VF_API=http://localhost:8090 VF_TOKEN=<admin-jwt> node scripts/license-keys.mjs import codes.txt --days 365
 *   VF_API=http://localhost:8090 VF_TOKEN=<admin-jwt> node scripts/license-keys.mjs list
 */
import { readFileSync, writeFileSync } from 'node:fs';

const base = (process.env.VF_API || 'http://localhost:8090').replace(/\/$/, '');
const token = process.env.VF_TOKEN || '';
const [cmd, ...args] = process.argv.slice(2);

if (!token) {
  console.error('请先设置 VF_TOKEN（管理员账号的 JWT，邮箱需包含在 APP_ADMIN_EMAILS 中）');
  process.exit(1);
}

async function call(path, method = 'GET', body) {
  const res = await fetch(`${base}${path}`, {
    method,
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
    ...(body ? { body: JSON.stringify(body) } : {}),
  });
  const text = await res.text();
  let data;
  try { data = JSON.parse(text); } catch { data = { message: text }; }
  if (!res.ok || data.code !== 0) throw new Error(`${res.status} ${data.message || text}`);
  return data.data;
}

function arg(name, fallback) {
  const i = args.indexOf(`--${name}`);
  return i >= 0 && args[i + 1] ? args[i + 1] : fallback;
}

try {
  if (cmd === 'generate') {
    const count = Number.parseInt(args[0] || '10', 10);
    const result = await call('/api/license/keys/batch', 'POST', {
      count,
      planType: arg('plan', 'PRO'),
      durationDays: Number.parseInt(arg('days', '365'), 10),
      quota: Number.parseInt(arg('quota', '3'), 10),
      batch: arg('batch', `CLI-${new Date().toISOString().slice(0, 10)}`),
    });
    const out = arg('out', '');
    if (out) writeFileSync(out, `${result.codes.join('\n')}\n`, 'utf8');
    else console.log(result.codes.join('\n'));
    console.error(`已生成 ${result.codes.length} 个兑换码${out ? `，明文写入 ${out}` : '（明文仅显示一次）'}`);
  } else if (cmd === 'import') {
    const file = args[0];
    if (!file) throw new Error('请提供兑换码文本文件');
    const codes = readFileSync(file, 'utf8').split(/\r?\n|,|\s+/).map((s) => s.trim()).filter(Boolean);
    const result = await call('/api/license/keys/import', 'POST', {
      codes,
      planType: arg('plan', 'PRO'),
      durationDays: Number.parseInt(arg('days', '365'), 10),
      quota: Number.parseInt(arg('quota', '3'), 10),
      batch: arg('batch', `IMPORT-${new Date().toISOString().slice(0, 10)}`),
    });
    console.log(`已导入 ${result.codes.length} / ${codes.length} 个兑换码`);
  } else if (cmd === 'list') {
    const keys = await call(`/api/license/keys${arg('status', '') ? `?status=${arg('status')}` : ''}`);
    console.log(keys.map((k) => `${k.codeHint}\t${k.status}\t${k.planType}\t${k.batch || ''}`).join('\n'));
  } else {
    console.error('用法: generate <数量> | import <文件> | list');
    process.exit(1);
  }
} catch (e) {
  console.error(`失败：${e.message}`);
  process.exit(1);
}

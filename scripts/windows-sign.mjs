#!/usr/bin/env node
/**
 * Tauri bundle.windows.signCommand：仅在 CI 注入 WINDOWS_CERTIFICATE / WINDOWS_CERTIFICATE_PASSWORD 时签名。
 * 未配置证书时直接放行（保持自部署/本地构建可用），避免打包失败。
 * 用法：node scripts/windows-sign.mjs <target.exe>
 */
import { execFileSync } from 'node:child_process';
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { basename, join } from 'node:path';

const target = process.argv[2];
const certB64 = process.env.WINDOWS_CERTIFICATE || '';
const certPassword = process.env.WINDOWS_CERTIFICATE_PASSWORD || '';
const timestampUrl = process.env.WINDOWS_TIMESTAMP_URL || 'http://timestamp.digicert.com';

if (!target || !certB64 || !certPassword) {
  if (!certB64) console.log('[sign] WINDOWS_CERTIFICATE 未配置，跳过 Windows 代码签名');
  process.exit(0);
}

const dir = mkdtempSync(join(tmpdir(), 'vf-sign-'));
const pfx = join(dir, 'vaultflow.pfx');
try {
  writeFileSync(pfx, Buffer.from(certB64.replace(/\s+/g, ''), 'base64'));
  const signtool = process.env.SIGNTOOL_PATH || 'signtool';
  execFileSync(signtool, [
    'sign', '/f', pfx, '/p', certPassword,
    '/tr', timestampUrl, '/td', 'sha256', '/fd', 'sha256',
    '/d', 'VaultFlow', '/du', 'https://vaultflow.cn',
    target,
  ], { stdio: 'inherit' });
  console.log(`[sign] 已签名 ${basename(target)}`);
} finally {
  rmSync(dir, { recursive: true, force: true });
}

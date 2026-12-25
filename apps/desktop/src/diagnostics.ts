/** 轻量脱敏诊断日志：环形缓冲 + 一键复制 + 可选匿名上报，绝不采集笔记正文与密钥。 */
import { ApiClient } from '@vaultflow/api-sdk';
import { getApiBaseUrl } from './apiBase';

export type DiagLevel = 'ERROR' | 'WARN' | 'INFO';

export interface DiagEntry {
  ts: string;
  level: DiagLevel;
  channel: string;
  errorType: string;
  message: string;
  stack?: string;
}

const MAX_ENTRIES = 200;
const OPT_IN_KEY = 'vaultflow.diagnostics.upload.v1';
const entries: DiagEntry[] = [];

/** 脱敏：密钥、令牌、邮箱、Bearer、长随机串统一替换，不保留任何正文。 */
export function sanitizeDiagnosticsText(raw: string, max = 500): string {
  const text = (raw || '')
    .replace(/(api[_-]?key|secret|password|token|authorization|code)\s*[:=]\s*\S+/gi, '$1=<redacted>')
    .replace(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g, '<email>')
    .replace(/bearer\s+[A-Za-z0-9._-]+/gi, 'Bearer <redacted>')
    .replace(/vf_pat_[A-Za-z0-9_-]+/g, 'vf_pat_<redacted>')
    .replace(/[A-Fa-f0-9]{32,}/g, '<hex>')
    .replace(/\s+/g, ' ')
    .trim();
  return text.length > max ? `${text.slice(0, max)}…` : text;
}

function push(level: DiagLevel, channel: string, errorType: string, message: string, stack?: string): void {
  entries.push({
    ts: new Date().toISOString(),
    level,
    channel,
    errorType: sanitizeDiagnosticsText(errorType, 128),
    message: sanitizeDiagnosticsText(message, 500),
    stack: stack ? sanitizeDiagnosticsText(stack, 400) : undefined,
  });
  if (entries.length > MAX_ENTRIES) entries.splice(0, entries.length - MAX_ENTRIES);
}

export function recordError(error: unknown, context = 'app'): void {
  const err = error instanceof Error ? error : new Error(String(error));
  push('ERROR', context, err.name || 'Error', err.message, err.stack);
}

export function recordWarn(message: string, context = 'app'): void {
  push('WARN', context, 'Warning', message);
}

export function recordInfo(message: string, context = 'app'): void {
  push('INFO', context, 'Info', message);
}

export function diagnosticsUploadEnabled(): boolean {
  try { return localStorage.getItem(OPT_IN_KEY) === '1'; } catch { return false; }
}

export function setDiagnosticsUploadEnabled(enabled: boolean): void {
  try { localStorage.setItem(OPT_IN_KEY, enabled ? '1' : '0'); } catch { /* 忽略 */ }
}

/** 一键复制的诊断信息（已脱敏，不含笔记正文）。 */
export function buildDiagnosticsText(): string {
  const lines = [
    `VaultFlow Diagnostics v${__VAULTFLOW_VERSION__}`,
    `Time: ${new Date().toISOString()}`,
    `Platform: ${navigator.platform || 'unknown'} / ${navigator.userAgent.slice(0, 80)}`,
    `API: ${getApiBaseUrl()}`,
    `Upload: ${diagnosticsUploadEnabled() ? 'on' : 'off'}`,
    `Entries: ${entries.length}`,
    '',
  ];
  for (const e of entries.slice(-40)) {
    lines.push(`[${e.ts}] ${e.level} (${e.channel}) ${e.errorType}: ${e.message}`);
    if (e.stack) lines.push(`  stack: ${e.stack}`);
  }
  return lines.join('\n');
}

export async function copyDiagnosticsText(): Promise<string> {
  const text = buildDiagnosticsText();
  if (navigator.clipboard?.writeText) {
    try { await navigator.clipboard.writeText(text); return text; } catch { /* 回退 execCommand */ }
  }
  const area = document.createElement('textarea');
  area.value = text;
  area.style.position = 'fixed';
  area.style.opacity = '0';
  document.body.appendChild(area);
  area.select();
  document.execCommand('copy');
  area.remove();
  return text;
}

/** 仅在用户显式开启「匿名崩溃上报」时发送最近一条 ERROR。 */
export async function reportLastError(): Promise<void> {
  if (!diagnosticsUploadEnabled()) return;
  const last = [...entries].reverse().find((e) => e.level === 'ERROR');
  if (!last) return;
  try {
    const api = new ApiClient({ baseUrl: () => getApiBaseUrl(), getToken: () => localStorage.getItem('workbench.token.v1') });
    await api.reportDiagnostic({
      level: last.level,
      channel: last.channel,
      appVersion: __VAULTFLOW_VERSION__,
      errorType: last.errorType,
      message: last.message,
      stack: last.stack,
    });
  } catch { /* 上报失败绝不影响主流程 */ }
}

export function installDiagnosticsHooks(): void {
  window.addEventListener('error', (event) => {
    recordError(event.error || new Error(event.message || 'window.error'), 'runtime');
    void reportLastError();
  });
  window.addEventListener('unhandledrejection', (event) => {
    recordError(event.reason, 'promise');
    void reportLastError();
  });
}

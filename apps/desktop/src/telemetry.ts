/** 脱敏遥测：仅 6 类枚举事件、耗时与错误码，不含笔记正文/附件/密钥；可随时关闭。 */
import { ApiClient } from '@vaultflow/api-sdk';
import type { FreePlanCode, PlanType, TelemetryEventInput, TelemetryEventName } from '@vaultflow/shared-types';
import { getApiBaseUrl } from './apiBase';
import { getDeviceFingerprint } from './license';

const ENABLED_KEY = 'vaultflow.telemetry.enabled.v1';
const PLAN_KEY = 'vaultflow.plan-code.v1';
const MAX_QUEUE = 50;
const FLUSH_MS = 3000;

let queue: TelemetryEventInput[] = [];
let timer: number | null = null;

export function telemetryEnabled(): boolean {
  try { return localStorage.getItem(ENABLED_KEY) !== '0'; } catch { return true; }
}

export function setTelemetryEnabled(enabled: boolean): void {
  try { localStorage.setItem(ENABLED_KEY, enabled ? '1' : '0'); } catch { /* 忽略 */ }
  if (!enabled) {
    queue = [];
    if (timer !== null) { clearTimeout(timer); timer = null; }
  }
}

export function setActivePlanCode(planCode: string): void {
  try { localStorage.setItem(PLAN_KEY, planCode); } catch { /* 忽略 */ }
}

const PLAN_CODES = new Set<string>(['FREE_BASE', 'CLAUDE_TRIAL', 'FREE_PRO', 'FREE', 'PRO', 'CLOUD']);

function currentPlanCode(): FreePlanCode | PlanType {
  try {
    const value = localStorage.getItem(PLAN_KEY);
    if (value && PLAN_CODES.has(value)) return value as FreePlanCode | PlanType;
  } catch { /* 忽略 */ }
  return 'FREE_BASE';
}

function normalizeErrorCode(raw?: string): string | undefined {
  if (!raw) return undefined;
  const clean = raw.toUpperCase().replace(/[^A-Z0-9_]/g, '').slice(0, 32);
  return clean || undefined;
}

export function track(event: TelemetryEventName, opts: { durationMs?: number; errorCode?: string } = {}): void {
  if (!telemetryEnabled()) return;
  queue.push({
    event,
    durationMs: Math.max(0, Math.min(600000, Math.round(opts.durationMs ?? 0))),
    errorCode: normalizeErrorCode(opts.errorCode),
    appVersion: __VAULTFLOW_VERSION__,
    platform: 'desktop',
    planCode: currentPlanCode(),
  });
  if (queue.length > MAX_QUEUE) queue.splice(0, queue.length - MAX_QUEUE);
  if (queue.length >= 10) void flushTelemetry();
  else if (timer === null) {
    timer = window.setTimeout(() => { void flushTelemetry(); }, FLUSH_MS);
  }
}

export async function flushTelemetry(): Promise<void> {
  if (timer !== null) { clearTimeout(timer); timer = null; }
  if (!telemetryEnabled() || queue.length === 0) return;
  const events = queue.splice(0, MAX_QUEUE);
  try {
    const anonymousId = await getDeviceFingerprint();
    const api = new ApiClient({
      baseUrl: () => getApiBaseUrl(),
      getToken: () => localStorage.getItem('workbench.token.v1'),
    });
    await api.sendTelemetry({ anonymousId, events });
  } catch { /* 遥测失败绝不影响主流程 */ }
}

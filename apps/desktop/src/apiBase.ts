/**
 * 桌面端后端地址：URL ?api= > 手动设置(远程地址) > 构建期 VITE_API_BASE_URL > 自动探测 > 默认 8090。
 * 本机显式地址（历史遗留的 localhost:8080/8081 等）若与探测到的 VaultFlow 服务不一致，自动纠正到正确端口。
 */
export const API_BASE_KEY = 'vaultflow.apiBase.v1';
export const DEFAULT_BASE_URL = 'http://localhost:8090';
const CANDIDATE_BASES = ['http://localhost:8090', 'http://localhost:8081', 'http://localhost:8082'];

let detectedBase = '';

function explicitBase(): string {
  try {
    const query = new URLSearchParams(window.location.search).get('api')?.trim().replace(/\/$/, '');
    if (query && /^https?:\/\//i.test(query)) return query;
    const env = (import.meta.env.VITE_API_BASE_URL || '').trim().replace(/\/$/, '');
    if (env) return env;
    const saved = localStorage.getItem(API_BASE_KEY)?.trim().replace(/\/$/, '');
    if (saved) return saved;
  } catch { /* 隐私模式忽略 */ }
  return '';
}

function isLocalBase(url: string): boolean {
  return /^https?:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/i.test(url);
}

export function getApiBaseUrl(): string {
  const explicit = explicitBase();
  // 显式地址是本机旧端口但探测到真正的 VaultFlow 服务时，以探测结果为准
  if (explicit && (!isLocalBase(explicit) || !detectedBase || detectedBase === explicit)) return explicit;
  return detectedBase || explicit || DEFAULT_BASE_URL;
}

/** 是否由用户显式指定（含 ?api=、构建期环境变量、手动保存） */
export function hasExplicitApiBase(): boolean {
  const explicit = explicitBase();
  return Boolean(explicit) && getApiBaseUrl() === explicit;
}

/** 自动探测本机 VaultFlow 后端，返回生效地址。 */
export async function detectApiBaseUrl(_force = false): Promise<string> {
  for (const base of CANDIDATE_BASES) {
    try {
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), 1200);
      const res = await fetch(`${base}/api/version`, { signal: controller.signal });
      clearTimeout(timer);
      if (!res.ok) continue;
      const body = await res.json() as { code?: number; data?: { version?: string } };
      if (body?.code === 0 && body?.data?.version) {
        detectedBase = base;
        return base;
      }
    } catch { /* 端口未开或非 VaultFlow，继续试下一个 */ }
  }
  return getApiBaseUrl();
}

export function setApiBaseUrl(url: string): void {
  const normalized = url.trim().replace(/\/$/, '');
  detectedBase = '';
  if (normalized) localStorage.setItem(API_BASE_KEY, normalized);
  else localStorage.removeItem(API_BASE_KEY);
}

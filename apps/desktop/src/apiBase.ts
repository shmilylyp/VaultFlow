/** 桌面端后端地址：构建期 VITE_API_BASE_URL > 运行时 localStorage > 默认本机。 */
export const API_BASE_KEY = 'vaultflow.apiBase.v1';
export const DEFAULT_BASE_URL = 'http://localhost:8080';

export function getApiBaseUrl(): string {
  try {
    const env = (import.meta.env.VITE_API_BASE_URL || '').trim().replace(/\/$/, '');
    if (env) return env;
    const saved = localStorage.getItem(API_BASE_KEY)?.trim().replace(/\/$/, '');
    if (saved) return saved;
  } catch { /* 隐私模式忽略 */ }
  return DEFAULT_BASE_URL;
}

export function setApiBaseUrl(url: string): void {
  const normalized = url.trim().replace(/\/$/, '');
  if (normalized) localStorage.setItem(API_BASE_KEY, normalized);
  else localStorage.removeItem(API_BASE_KEY);
}

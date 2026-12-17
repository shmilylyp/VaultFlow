/// <reference types="vite/client" />

declare module '*.vue' {
  import type { DefineComponent } from 'vue';
  const component: DefineComponent<Record<string, unknown>, Record<string, unknown>, unknown>;
  export default component;
}

/** uni-app 运行时全局 API 的最小类型声明（typecheck 用）。 */
interface UniStorageResult<T> { data: T }
interface UniNavigateOptions { url: string }
interface UniRequestOptions<T> {
  url: string;
  method?: string;
  data?: unknown;
  header?: Record<string, string>;
  success?: (res: { statusCode: number; data: T }) => void;
  fail?: (err: unknown) => void;
  complete?: () => void;
}
interface UniGlobal {
  getStorageSync<T = string>(key: string): T;
  setStorageSync(key: string, data: unknown): void;
  removeStorageSync(key: string): void;
  navigateTo(options: UniNavigateOptions): void;
  redirectTo(options: UniNavigateOptions): void;
  navigateBack(options?: { delta?: number }): void;
  showToast(options: { title: string; icon?: 'success' | 'error' | 'none' }): void;
  showLoading(options: { title: string }): void;
  hideLoading(): void;
  request<T = unknown>(options: UniRequestOptions<T>): void;
  stopPullDownRefresh?(): void;
  startPullDownRefresh?(): void;
}
declare const uni: UniGlobal;

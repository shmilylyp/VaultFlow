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
  /** 'json' 自动解析；'string'/'text' 返回原始文本（SSE 用） */
  dataType?: string;
  responseType?: 'text' | 'arraybuffer';
  success?: (res: { statusCode: number; data: T }) => void;
  fail?: (err: unknown) => void;
  complete?: () => void;
}
interface UniChooseImageOptions {
  count?: number;
  sizeType?: Array<'original' | 'compressed'>;
  sourceType?: Array<'album' | 'camera'>;
  success?: (res: { tempFilePaths: string[] }) => void;
  fail?: (err: unknown) => void;
}
interface UniUploadFileOptions {
  url: string;
  filePath: string;
  name: string;
  header?: Record<string, string>;
  success?: (res: { statusCode: number; data: string }) => void;
  fail?: (err: unknown) => void;
}
interface UniRecorderManager {
  start(options: { format?: 'mp3' | 'aac'; duration?: number; sampleRate?: number }): void;
  stop(): void;
  onStart(cb: () => void): void;
  onStop(cb: (res: { tempFilePath: string; duration: number }) => void): void;
  onError(cb: (err: unknown) => void): void;
}
interface UniGlobal {
  getStorageSync<T = string>(key: string): T;
  setStorageSync(key: string, data: unknown): void;
  removeStorageSync(key: string): void;
  navigateTo(options: UniNavigateOptions): void;
  redirectTo(options: UniNavigateOptions): void;
  reLaunch(options: UniNavigateOptions): void;
  navigateBack(options?: { delta?: number }): void;
  showToast(options: { title: string; icon?: 'success' | 'error' | 'none' }): void;
  showLoading(options: { title: string }): void;
  hideLoading(): void;
  request<T = unknown>(options: UniRequestOptions<T>): void;
  chooseImage(options: UniChooseImageOptions): void;
  uploadFile(options: UniUploadFileOptions): void;
  getRecorderManager(): UniRecorderManager;
  getFileSystemManager?(): { readFile(options: { filePath: string; encoding: string; success: (res: { data: string | ArrayBuffer }) => void; fail: (err: unknown) => void }): void };
  stopPullDownRefresh?(): void;
  startPullDownRefresh?(): void;
}
declare const uni: UniGlobal;
declare function getCurrentPages(): unknown[];

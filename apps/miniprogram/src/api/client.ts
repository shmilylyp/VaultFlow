import { ApiClient } from '@vaultflow/api-sdk';
// #ifdef H5
import * as cloudBackend from './cloudClient';
// #endif

/**
 * 后端地址优先级：VITE_API_BASE_URL > 运行时 localStorage > URL ?api= > 同源（网关反代）> localhost:8090。
 * 手机安装 PWA 后可在地址后可加 ?api=https://你的后端域名 一次性绑定后端，无需重新打包。
 */
const API_BASE_KEY = 'vaultflow.apiBase.v1';
const ENV_BASE_URL = (import.meta.env.VITE_API_BASE_URL || '').trim().replace(/\/$/, '');
const HOST = typeof location !== 'undefined' ? location.hostname : '';
function resolveBaseUrl(): string {
  if (ENV_BASE_URL) return ENV_BASE_URL;
  try {
    const saved = typeof localStorage !== 'undefined' ? localStorage.getItem(API_BASE_KEY) : null;
    if (saved) return saved.trim().replace(/\/$/, '');
    if (typeof location !== 'undefined') {
      const query = new URLSearchParams(location.search).get('api')?.trim().replace(/\/$/, '');
      if (query) {
        localStorage.setItem(API_BASE_KEY, query);
        return query;
      }
    }
  } catch { /* 隐私模式忽略 */ }
  return HOST && HOST !== 'localhost' && HOST !== '127.0.0.1' ? '' : 'http://localhost:8090';
}
const BASE_URL = resolveBaseUrl();
const FULL_BASE_URL = BASE_URL || (typeof location !== 'undefined' ? location.origin : 'http://localhost:8090');
const TOKEN_KEY = 'vaultflow.token.v1';

/** 把 uni.request 包装成 api-sdk 可消费的 fetch 形态。 */
function uniFetcher(url: string, init: RequestInit): Promise<{ status: number; json: () => Promise<unknown> }> {
  return new Promise((resolve, reject) => {
    uni.request<unknown>({
      url,
      method: (init.method ?? 'GET').toUpperCase(),
      data: typeof init.body === 'string' ? JSON.parse(init.body) : (init.body as object | undefined),
      header: init.headers as Record<string, string> | undefined,
      success: (res) => resolve({ status: res.statusCode, json: async () => res.data }),
      fail: reject,
    });
  });
}

/** 把 uni.uploadFile 包装为 api-sdk 文件上传实现（第 7 周 OCR/ASR）。 */
function uniFileUploader(path: string, filePath: string, name: string): Promise<{ status: number; json: () => Promise<unknown> }> {
  return new Promise((resolve, reject) => {
    const token = uni.getStorageSync<string | null>(TOKEN_KEY) || '';
    uni.uploadFile({
      url: `${FULL_BASE_URL}${path}`,
      filePath,
      name,
      header: token ? { Authorization: `Bearer ${token}` } : {},
      success: (res) => {
        let parsed: unknown = {};
        try { parsed = typeof res.data === 'string' ? JSON.parse(res.data) : res.data; } catch { parsed = {}; }
        resolve({ status: res.statusCode, json: async () => parsed });
      },
      fail: reject,
    });
  });
}

/** SSE 流式对话：小程序请求完成后一次性拿原始事件文本，由 SDK 解析 delta（第 9 周）。 */
function uniStreamFetcher(path: string, body: unknown): Promise<{ status: number; body: string }> {
  return new Promise((resolve, reject) => {
    const token = uni.getStorageSync<string | null>(TOKEN_KEY) || '';
    uni.request<string>({
      url: `${FULL_BASE_URL}${path}`,
      method: 'POST',
      data: body,
      dataType: 'string',
      responseType: 'text',
      header: {
        'Content-Type': 'application/json',
        Accept: 'text/event-stream',
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
      },
      success: (res) => resolve({ status: res.statusCode, body: String(res.data ?? '') }),
      fail: reject,
    });
  });
}

const localApi = new ApiClient({
  baseUrl: BASE_URL,
  getToken: () => uni.getStorageSync<string | null>(TOKEN_KEY) || null,
  onUnauthorized: () => uni.removeStorageSync(TOKEN_KEY),
  fetcher: uniFetcher,
  fileUploader: uniFileUploader,
  streamFetcher: uniStreamFetcher,
});

/** 仅在 WorkBuddy 保留域名下走云服务；自有域名（如 vaultflow.shmilylyp.cn）走自建后端。 */
export const isCloudBackend =
  typeof location !== 'undefined' &&
  location.protocol === 'https:' &&
  (HOST.endsWith('.app.workbuddy.host') || HOST.endsWith('.workbuddy.link')) &&
  !BASE_URL;

function resolveApi(): ApiClient {
  // #ifdef H5
  if (isCloudBackend) {
    return Object.assign(Object.create(localApi) as ApiClient, {
      sendCode: cloudBackend.sendCode,
      login: cloudBackend.login,
      register: cloudBackend.register,
      listNotes: cloudBackend.listNotes,
      getNote: cloudBackend.getNote,
      createNote: cloudBackend.createNote,
      updateNote: cloudBackend.updateNote,
      aiChatStream: cloudBackend.aiChatStream,
      askKnowledge: cloudBackend.askKnowledge,
      listAiProviders: cloudBackend.listAiProviders,
    });
  }
  // #endif
  return localApi;
}

export const api: ApiClient = resolveApi();
export { TOKEN_KEY };

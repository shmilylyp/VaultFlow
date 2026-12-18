import { ApiClient } from '@vaultflow/api-sdk';

/** 默认后端地址；生产可替换为网关域名。 */
const DEFAULT_BASE_URL = 'http://localhost:8080';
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
      url: `${DEFAULT_BASE_URL}${path}`,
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
      url: `${DEFAULT_BASE_URL}${path}`,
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

export const api = new ApiClient({
  baseUrl: DEFAULT_BASE_URL,
  getToken: () => uni.getStorageSync<string | null>(TOKEN_KEY) || null,
  onUnauthorized: () => uni.removeStorageSync(TOKEN_KEY),
  fetcher: uniFetcher,
  fileUploader: uniFileUploader,
  streamFetcher: uniStreamFetcher,
});

export { TOKEN_KEY };

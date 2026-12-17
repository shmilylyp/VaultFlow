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

export const api = new ApiClient({
  baseUrl: DEFAULT_BASE_URL,
  getToken: () => uni.getStorageSync<string | null>(TOKEN_KEY) || null,
  onUnauthorized: () => uni.removeStorageSync(TOKEN_KEY),
  fetcher: uniFetcher,
});

export { TOKEN_KEY };

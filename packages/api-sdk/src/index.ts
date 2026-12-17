import type {
  ApiResponse,
  LoginRequest,
  LoginResponse,
  Note,
  SyncChange,
  SyncPullResult,
  SyncPushResult,
  SyncStatus,
} from '@vaultflow/shared-types';

export interface ApiClientOptions {
  baseUrl: string;
  getToken?: () => string | null;
  onUnauthorized?: () => void;
  timeoutMs?: number;
}

export class ApiError extends Error {
  constructor(public code: number, message: string) {
    super(message);
    this.name = 'ApiError';
  }
}

export class ApiClient {
  private token: string | null = null;

  constructor(private options: ApiClientOptions) {}

  setToken(token: string | null): void {
    this.token = token;
  }

  private async request<T>(path: string, init: RequestInit = {}): Promise<T> {
    const token = this.options.getToken?.() ?? this.token;
    const headers: Record<string, string> = {
      'Content-Type': 'application/json',
      ...(init.headers as Record<string, string> | undefined),
    };
    if (token) headers['Authorization'] = `Bearer ${token}`;

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), this.options.timeoutMs ?? 15000);
    let res: Response;
    try {
      res = await fetch(`${this.options.baseUrl}${path}`, {
        ...init,
        headers,
        signal: controller.signal,
      });
    } catch (e) {
      clearTimeout(timer);
      throw new ApiError(-1, `网络错误: ${String(e)}`);
    }
    clearTimeout(timer);

    if (res.status === 401) {
      this.options.onUnauthorized?.();
      throw new ApiError(401, '登录已过期');
    }
    if (!res.ok) throw new ApiError(res.status, `HTTP ${res.status}`);

    const body = (await res.json()) as ApiResponse<T>;
    if (body.code !== 0) throw new ApiError(body.code, body.message);
    return body.data;
  }

  login(data: LoginRequest): Promise<LoginResponse> {
    return this.request('/api/auth/login', { method: 'POST', body: JSON.stringify(data) });
  }

  listNotes(page = 1, size = 50): Promise<{ records: Note[]; total: number }> {
    return this.request(`/api/notes?page=${page}&size=${size}`);
  }

  getNote(id: string): Promise<Note> {
    return this.request(`/api/notes/${id}`);
  }

  createNote(dto: Partial<Note>): Promise<Note> {
    return this.request('/api/notes', { method: 'POST', body: JSON.stringify(dto) });
  }

  updateNote(id: string, dto: Partial<Note>): Promise<Note> {
    return this.request(`/api/notes/${id}`, { method: 'PUT', body: JSON.stringify(dto) });
  }

  deleteNote(id: string): Promise<void> {
    return this.request(`/api/notes/${id}`, { method: 'DELETE' });
  }

  syncStatus(): Promise<SyncStatus> {
    return this.request('/api/sync/status');
  }

  syncTest(): Promise<boolean> {
    return this.request('/api/sync/test', { method: 'POST' });
  }

  pullNotes(cursor: string): Promise<SyncPullResult> {
    return this.request(`/api/sync/pull?cursor=${encodeURIComponent(cursor)}`);
  }

  pushNotes(changes: SyncChange[]): Promise<SyncPushResult> {
    return this.request('/api/sync/push', {
      method: 'POST',
      body: JSON.stringify({ changes }),
    });
  }
}

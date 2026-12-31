import type {
  AccessTokenCreateReq,
  AccessTokenCreateResp,
  AccessTokenView,
  ActivateLicenseReq,
  AgentConfig,
  AttachmentView,
  DiagnosticReportReq,
  AiChatStreamRequest,
  AiProviderSaveRequest,
  ApiCallLog,
  BillingView,
  AiProviderView,
  ApiResponse,
  AiQuotaView,
  ConflictResolution,
  ImportCommitResult,
  ImportPreview,
  LoginRequest,
  McpEndpointView,
  OpsAlertItem,
  OpsLicenseEvent,
  OpsOverview,
  OpsUsageRank,
  OpsUserView,
  ModerationResult,
  ModerationStatus,
  PublishWorkflowView,
  PublishCheckItem,
  AccountDeleteResult,
  SyncConflictView,
  TopupOrderView,
  TopupPack,
  KnowledgeAskResult,
  KnowledgeHit,
  LicenseKeyBatchReq,
  LicenseKeyBatchResp,
  LicenseClaimReq,
  LicenseClaimResp,
  LicenseKeyImportReq,
  LicenseKeyView,
  LicenseStatusView,
  TelemetryBatchReq,
  TelemetryBatchResp,
  LoginResponse,
  PairingClaimResp,
  PairingCodeResp,
  PairingStatusResp,
  LocalFileConfig,
  LocalFileExportResult,
  LocalFileRevealResult,
  LocalFileSaveResult,
  MailStatus,
  Note,
  ProfileUpdateRequest,
  RegisterRequest,
  UserProfile,
  NotificationView,
  PublishDraft,
  ShareComment,
  ShareLink,
  SharedNoteView,
  SyncChange,
  SyncConfigSaveRequest,
  SyncConfigView,
  SyncProviderInfo,
  SyncPullResult,
  SyncPushResult,
  SyncStatus,
  SyncTestResult,
  ToolCallResult,
  VersionInfo,
} from '@vaultflow/shared-types';

export interface ApiClientOptions {
  /** 静态地址，或动态返回地址的函数（用于运行时自动探测/切换后端） */
  baseUrl: string | (() => string);
  getToken?: () => string | null;
  onUnauthorized?: () => void;
  timeoutMs?: number;
  /** 小程序等无 fetch 环境可注入自定义请求实现（第 5 周）。 */
  fetcher?: (url: string, init: RequestInit) => Promise<{ status: number; json: () => Promise<unknown> }>;
  /** 小程序无 FormData/Blob，可注入基于 uni.uploadFile 的文件上传实现（第 7 周）。 */
  fileUploader?: (path: string, filePath: string, name: string) => Promise<{ status: number; json: () => Promise<unknown> }>;
  /** 小程序无 fetch 流，可注入自定义 SSE 实现，返回原始事件文本（第 9 周）。 */
  streamFetcher?: (path: string, body: unknown) => Promise<{ status: number; body: string }>;
}

export class ApiError extends Error {
  constructor(public code: number, message: string) {
    super(message);
    this.name = 'ApiError';
  }
}

/** 后端 Note.tags 为逗号分隔字符串，前端统一为数组（小程序/桌面端共用）。 */
function normalizeNote(raw: Note): Note {
  const value: unknown = raw.tags;
  const tags = Array.isArray(value)
    ? value.filter((tag): tag is string => typeof tag === 'string')
    : typeof value === 'string'
      ? value.split(',').map((tag) => tag.trim()).filter(Boolean)
      : [];
  return { ...raw, tags, folderId: raw.folderId || null };
}

/** 写回后端时把 tags 数组还原为逗号字符串。 */
function toNoteRequest(dto: Partial<Note>): Record<string, unknown> {
  const body: Record<string, unknown> = { ...dto };
  if (Array.isArray(dto.tags)) body.tags = dto.tags.join(',');
  return body;
}

export class ApiClient {
  private token: string | null = null;

  constructor(private options: ApiClientOptions) {}

  private get base(): string {
    return typeof this.options.baseUrl === 'function' ? this.options.baseUrl() : this.options.baseUrl;
  }

  setToken(token: string | null): void {
    this.token = token;
  }

  private async request<T>(path: string, init: RequestInit = {}): Promise<T> {
    const token = this.options.getToken?.() ?? this.token;
    // FormData 由运行时自动设置 multipart 边界，不能手动指定 Content-Type
    const isForm = typeof FormData !== 'undefined' && init.body instanceof FormData;
    const headers: Record<string, string> = isForm
      ? {}
      : { 'Content-Type': 'application/json', ...(init.headers as Record<string, string> | undefined) };
    if (token) headers['Authorization'] = `Bearer ${token}`;

    const url = `${this.base}${path}`;
    const fetcher = this.options.fetcher;
    let res: { status: number; ok: boolean; json: () => Promise<unknown> };
    if (fetcher) {
      // 注入实现自行处理超时（uni.request），不依赖 AbortController
      try {
        const raw = await fetcher(url, { ...init, headers });
        res = { ...raw, ok: raw.status >= 200 && raw.status < 300 };
      } catch (e) {
        throw new ApiError(-1, `无法连接后端服务（${this.base}）。请确认服务已启动，或在「左侧菜单 → 系统与管理 → 界面与服务」修改后端地址；${String(e)}`);
      }
    } else {
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), this.options.timeoutMs ?? 15000);
      try {
        res = await fetch(url, { ...init, headers, signal: controller.signal });
      } catch (e) {
        clearTimeout(timer);
        throw new ApiError(-1, `无法连接后端服务（${this.base}）。请确认服务已启动，或在「左侧菜单 → 系统与管理 → 界面与服务」修改后端地址；${String(e)}`);
      }
      clearTimeout(timer);
    }

    if (res.status === 401) {
      this.options.onUnauthorized?.();
      throw new ApiError(401, '登录已失效，请重新登录（本地笔记不受影响）');
    }
    if (!res.ok) {
      let reason = `HTTP ${res.status}`;
      let hasReason = false;
      try {
        const errBody = await res.json() as { message?: unknown };
        if (typeof errBody?.message === 'string' && errBody.message.trim()) {
          reason = errBody.message;
          hasReason = true;
        }
      } catch { /* 非 JSON 错误响应保留 HTTP 状态 */ }
      if (res.status === 403 && !hasReason) {
        reason = 'HTTP 403：登录已失效，或当前后端地址连到了其他服务。请重新登录，或到「左侧菜单 → 系统与管理 → 界面与服务」点「重新检测」核对后端地址。';
      }
      throw new ApiError(res.status, reason);
    }

    const body = (await res.json()) as ApiResponse<T>;
    if (body.code !== 0) throw new ApiError(body.code, body.message);
    return body.data;
  }

  /** 邮件通道是否可用；未配置 SMTP 时注册可免验证码 */
  mailStatus(): Promise<MailStatus> {
    return this.request('/api/auth/mail-status');
  }

  /** 发送邮箱验证码（6 位数字，TTL 10 分钟，60 秒冷却） */
  sendCode(email: string): Promise<void> {
    return this.request('/api/auth/send-code', { method: 'POST', body: JSON.stringify({ email }) });
  }

  login(data: LoginRequest): Promise<LoginResponse> {
    return this.request('/api/auth/login', { method: 'POST', body: JSON.stringify(data) });
  }

  /** 邮箱注册，成功后直接返回 JWT（与登录响应结构一致）。 */
  register(data: RegisterRequest): Promise<LoginResponse> {
    return this.request('/api/auth/register', { method: 'POST', body: JSON.stringify(data) });
  }

  /** 当前登录用户个人信息（需 JWT）。 */
  profile(): Promise<UserProfile> {
    return this.request('/api/auth/profile');
  }

  /** 修改昵称与/或密码，成功后返回新 JWT。 */
  updateProfile(data: ProfileUpdateRequest): Promise<LoginResponse> {
    return this.request('/api/auth/profile', { method: 'PUT', body: JSON.stringify(data) });
  }

  // ---- 多端配对（第 17 周） ----

  /** 桌面端生成配对码（需 JWT）；每账号同时只有一个有效码。 */
  createPairingCode(): Promise<PairingCodeResp> {
    return this.request('/api/pairing/code', { method: 'POST', body: '{}' });
  }

  /** 桌面端轮询手机是否已领取配对码（需 JWT）。 */
  pairingStatus(code: string): Promise<PairingStatusResp> {
    return this.request(`/api/pairing/status?code=${encodeURIComponent(code)}`);
  }

  /** 手机端凭配对码领取一次性配对令牌（免登录）。 */
  claimPairing(code: string): Promise<PairingClaimResp> {
    return this.request('/api/pairing/claim', { method: 'POST', body: JSON.stringify({ code }) });
  }

  /** 手机端用一次性配对令牌换取正式 JWT，等同登录；令牌用后即焚。 */
  exchangePairing(pairingToken: string): Promise<LoginResponse> {
    return this.request('/api/pairing/exchange', { method: 'POST', body: JSON.stringify({ pairingToken }) });
  }

  // ---- 本地文件与打开所在目录 ----

  localFilesConfig(): Promise<LocalFileConfig> {
    return this.request('/api/local-files/config');
  }

  saveLocalFile(data: { title: string; content: string; folderPath?: string; directory?: string }): Promise<LocalFileSaveResult> {
    return this.request('/api/local-files/save', { method: 'POST', body: JSON.stringify(data) });
  }

  exportLocalNotes(data: {
    directory?: string;
    notes?: { title: string; contentMd: string; folderPath?: string }[];
    bundle?: 'FILES' | 'ZIP';
    zipName?: string;
    files?: { path: string; content: string }[];
  }): Promise<LocalFileExportResult> {
    return this.request('/api/local-files/export', { method: 'POST', body: JSON.stringify(data) });
  }

  revealLocalFile(filePath: string): Promise<LocalFileRevealResult> {
    return this.request('/api/local-files/reveal', { method: 'POST', body: JSON.stringify({ filePath }) });
  }

  async listNotes(page = 1, size = 50): Promise<{ records: Note[]; total: number }> {
    const result = await this.request<{ records: Note[]; total: number }>(`/api/notes?page=${page}&size=${size}`);
    return { ...result, records: result.records.map(normalizeNote) };
  }

  async getNote(id: string): Promise<Note> {
    return normalizeNote(await this.request<Note>(`/api/notes/${id}`));
  }

  async createNote(dto: Partial<Note>): Promise<Note> {
    return normalizeNote(await this.request<Note>('/api/notes', {
      method: 'POST', body: JSON.stringify(toNoteRequest(dto)),
    }));
  }

  async updateNote(id: string, dto: Partial<Note>): Promise<Note> {
    return normalizeNote(await this.request<Note>(`/api/notes/${id}`, {
      method: 'PUT', body: JSON.stringify(toNoteRequest(dto)),
    }));
  }

  deleteNote(id: string): Promise<void> {
    return this.request(`/api/notes/${id}`, { method: 'DELETE' });
  }

  /** 第 16 周：公开版本信息，供桌面端启动时检查更新。 */
  version(): Promise<VersionInfo> {
    return this.request('/api/version');
  }

  syncStatus(): Promise<SyncStatus> {
    return this.request('/api/sync/status');
  }

  syncTest(): Promise<boolean> {
    return this.request('/api/sync/test', { method: 'POST' });
  }

  /** 远程同步配置：按用户持久化，凭据加密存储且不回传明文 */
  getSyncConfig(): Promise<SyncConfigView> {
    return this.request('/api/sync/config');
  }

  saveSyncConfig(data: SyncConfigSaveRequest): Promise<SyncConfigView> {
    return this.request('/api/sync/config', {
      method: 'PUT',
      body: JSON.stringify(data),
    });
  }

  resetSyncConfig(): Promise<void> {
    return this.request('/api/sync/config', { method: 'DELETE' });
  }

  /** 第 8 周：同步提供者列表 / 切换 / 指定 provider 连通性测试。 */
  listSyncProviders(): Promise<SyncProviderInfo[]> {
    return this.request('/api/sync/providers');
  }

  switchSyncProvider(type: string): Promise<SyncStatus> {
    return this.request(`/api/sync/provider/${encodeURIComponent(type)}/switch`, { method: 'POST' });
  }

  testSyncProvider(type: string): Promise<boolean> {
    return this.request(`/api/sync/provider/${encodeURIComponent(type)}/test`, { method: 'POST' });
  }

  /** 带具体原因与修复建议的远程连接诊断 */
  diagnoseSyncProvider(type: string): Promise<SyncTestResult> {
    return this.request(`/api/sync/provider/${encodeURIComponent(type)}/diagnose`, { method: 'POST' });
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

  // ---- 知识库（第 10 周）----

  searchKnowledge(query: string, topK = 5): Promise<KnowledgeHit[]> {
    return this.request(`/api/knowledge/search?q=${encodeURIComponent(query)}&topK=${topK}`);
  }

  askKnowledge(question: string, topK = 5): Promise<KnowledgeAskResult> {
    return this.request('/api/knowledge/ask', {
      method: 'POST', body: JSON.stringify({ question, topK }),
    });
  }

  // ---- 分片上传与限流说明（第 15 周）----

  initUpload(filename: string, contentType: string, size: number, totalChunks: number): Promise<{
    uploadId: string; totalChunks: number; received: unknown;
  }> {
    return this.request('/api/upload/init', {
      method: 'POST',
      body: JSON.stringify({ filename, contentType, size, totalChunks }),
    });
  }

  /** 上传单个分片。桌面端传 Blob；小程序传本地路径走 fileUploader。 */
  async uploadChunk(uploadId: string, index: number, chunk: Blob | string, filename = 'chunk.bin'): Promise<void> {
    const path = `/api/upload/${uploadId}/chunk/${index}`;
    if (typeof chunk === 'string') {
      const uploader = this.options.fileUploader;
      if (!uploader) throw new ApiError(-1, '当前环境不支持分片上传');
      await uploader(path, chunk, filename);
      return;
    }
    const form = new FormData();
    form.append('file', chunk, filename);
    await this.request(path, { method: 'POST', body: form });
  }

  completeUpload(uploadId: string): Promise<{ uploadId: string; finalPath: string }> {
    return this.request(`/api/upload/${uploadId}/complete`, { method: 'POST' });
  }

  /** 合并完成后直接走 OCR/ASR，避免大文件一次性 multipart。 */
  aiRecognizeUploaded(kind: 'ocr' | 'asr', uploadId: string): Promise<{ markdown?: string; text?: string }> {
    return this.request(`/api/ai/${kind}/uploaded`, {
      method: 'POST',
      body: JSON.stringify({ uploadId }),
    });
  }

  // ---- 多平台发布草稿（第 14 周）----

  saveDraft(draft: { noteId?: string; platform: string; title: string; markdown: string; html: string }): Promise<PublishDraft> {
    return this.request('/api/publish/drafts', { method: 'POST', body: JSON.stringify(draft) });
  }

  listDrafts(platform?: string): Promise<PublishDraft[]> {
    const q = platform ? `?platform=${platform}` : '';
    return this.request(`/api/publish/drafts${q}`);
  }

  deleteDraft(id: string): Promise<void> {
    return this.request(`/api/publish/drafts/${id}`, { method: 'DELETE' });
  }

  markDraftPublished(id: string): Promise<PublishDraft> {
    return this.request(`/api/publish/drafts/${id}/published`, { method: 'POST' });
  }

  // ---- 公开分享与评论（第 13 周）----

  listShares(): Promise<ShareLink[]> {
    return this.request('/api/share/mine');
  }

  createShare(noteId: string, accessType: 'PUBLIC' | 'PASSWORD', password?: string, expireDays?: number): Promise<ShareLink> {
    return this.request('/api/share', {
      method: 'POST',
      body: JSON.stringify({ noteId, accessType, password, expireDays }),
    });
  }

  revokeShare(shareId: string): Promise<void> {
    return this.request(`/api/share/${shareId}`, { method: 'DELETE' });
  }

  /** 公开只读访问，无需登录；密码分享需传 password。 */
  viewShare(shareId: string, password?: string): Promise<SharedNoteView> {
    const query = password ? `?password=${encodeURIComponent(password)}` : '';
    return this.request(`/api/share/view/${shareId}${query}`);
  }

  listComments(shareId: string): Promise<ShareComment[]> {
    return this.request(`/api/share/${shareId}/comments`);
  }

  postComment(shareId: string, content: string, parentId?: string): Promise<ShareComment> {
    return this.request(`/api/share/${shareId}/comments`, {
      method: 'POST',
      body: JSON.stringify({ content, parentId }),
    });
  }

  notifications(unreadOnly = false): Promise<{ items: NotificationView[]; unread: number }> {
    return this.request(`/api/share/notifications?unreadOnly=${unreadOnly}`);
  }

  markNotificationRead(id: string): Promise<void> {
    return this.request(`/api/share/notifications/${id}/read`, { method: 'POST' });
  }

  // ---- Agent 工作流与双轨计费（第 12 周）----

  listAgentConfigs(): Promise<AgentConfig[]> {
    return this.request('/api/agent/configs');
  }

  saveAgentConfig(config: AgentConfig): Promise<AgentConfig> {
    return this.request('/api/agent/configs', { method: 'POST', body: JSON.stringify(config) });
  }

  deleteAgentConfig(id: string): Promise<void> {
    return this.request(`/api/agent/configs/${id}`, { method: 'DELETE' });
  }

  autoTag(noteId: string): Promise<{ tags: string[] }> {
    return this.request('/api/agent/auto-tag', { method: 'POST', body: JSON.stringify({ noteId }) });
  }

  generateWeeklyReport(): Promise<{ noteId: string; title: string }> {
    return this.request('/api/agent/weekly-report', { method: 'POST' });
  }

  billing(): Promise<BillingView> {
    return this.request('/api/agent/billing');
  }

  setBillingMode(mode: 'AUTO' | 'BYOK' | 'HOSTED'): Promise<BillingView> {
    return this.request('/api/agent/billing/mode', { method: 'POST', body: JSON.stringify({ mode }) });
  }

  callLogs(page = 1, size = 20): Promise<{ records: ApiCallLog[]; total: number }> {
    return this.request(`/api/agent/call-logs?page=${page}&size=${size}`);
  }

  // ---- 外部 AI 工具接入（PAT + 工具调用）----

  listTokens(): Promise<AccessTokenView[]> {
    return this.request('/api/tokens');
  }

  createToken(req: AccessTokenCreateReq): Promise<AccessTokenCreateResp> {
    return this.request('/api/tokens', { method: 'POST', body: JSON.stringify(req) });
  }

  revokeToken(id: string): Promise<void> {
    return this.request(`/api/tokens/${encodeURIComponent(id)}`, { method: 'DELETE' });
  }

  callTool(name: string, args: Record<string, unknown> = {}): Promise<ToolCallResult> {
    return this.request('/api/tools/call', { method: 'POST', body: JSON.stringify({ name, arguments: args }) });
  }

  // ---- 授权与权益（免费领码 / License Key / 设备指纹 / 离线凭证）----

  claimLicense(req: LicenseClaimReq): Promise<LicenseClaimResp> {
    return this.request('/api/license/claim', { method: 'POST', body: JSON.stringify(req) });
  }

  sendTelemetry(req: TelemetryBatchReq): Promise<TelemetryBatchResp> {
    return this.request('/api/telemetry/batch', { method: 'POST', body: JSON.stringify(req) });
  }

  licensePublicKey(): Promise<string> {
    return this.request('/api/license/public-key');
  }

  licenseStatus(fingerprint?: string): Promise<LicenseStatusView> {
    const query = fingerprint ? `?fingerprint=${encodeURIComponent(fingerprint)}` : '';
    return this.request('/api/license/status' + query);
  }

  activateLicense(req: ActivateLicenseReq): Promise<LicenseStatusView> {
    return this.request('/api/license/activate', { method: 'POST', body: JSON.stringify(req) });
  }

  licenseHeartbeat(deviceFingerprint: string, deviceName?: string): Promise<LicenseStatusView> {
    return this.request('/api/license/device/heartbeat', {
      method: 'POST', body: JSON.stringify({ deviceFingerprint, deviceName }),
    });
  }

  unbindLicenseDevice(deviceId: string, fingerprint?: string): Promise<LicenseStatusView> {
    const query = fingerprint ? `?fingerprint=${encodeURIComponent(fingerprint)}` : '';
    return this.request(`/api/license/devices/${encodeURIComponent(deviceId)}` + query,
      { method: 'DELETE' });
  }

  listLicenseKeys(status?: string): Promise<LicenseKeyView[]> {
    const query = status ? `?status=${encodeURIComponent(status)}` : '';
    return this.request('/api/license/keys' + query);
  }

  generateLicenseKeys(req: LicenseKeyBatchReq): Promise<LicenseKeyBatchResp> {
    return this.request('/api/license/keys/batch', { method: 'POST', body: JSON.stringify(req) });
  }

  importLicenseKeys(req: LicenseKeyImportReq): Promise<LicenseKeyBatchResp> {
    return this.request('/api/license/keys/import', { method: 'POST', body: JSON.stringify(req) });
  }

  revokeLicenseKey(id: string): Promise<void> {
    return this.request(`/api/license/keys/${encodeURIComponent(id)}/revoke`, { method: 'POST' });
  }

  // ---- 附件、全量导出与脱敏诊断 ----

  listAttachments(): Promise<AttachmentView[]> {
    return this.request('/api/upload/attachments');
  }

  /** 下载附件原始字节（自动携带 Bearer JWT，供一键全量导出打包）。 */
  async fetchAttachmentBlob(identifier: string): Promise<Blob> {
    const path = `/api/upload/${encodeURIComponent(identifier)}/file`;
    const token = this.options.getToken?.() ?? this.token;
    const headers: Record<string, string> = token ? { Authorization: `Bearer ${token}` } : {};
    const response = await fetch(`${this.base}${path}`, { headers });
    if (!response.ok) throw new ApiError(response.status, `附件下载失败（HTTP ${response.status}）`);
    return response.blob();
  }

  reportDiagnostic(req: DiagnosticReportReq): Promise<string> {
    return this.request('/api/diagnostics/report', { method: 'POST', body: JSON.stringify(req) });
  }

  // ---- BYOK AI（第 6 周）----

  listAiProviders(): Promise<AiProviderView[]> {
    return this.request('/api/ai/providers');
  }

  saveAiProvider(data: AiProviderSaveRequest): Promise<AiProviderView> {
    return this.request('/api/ai/providers', { method: 'POST', body: JSON.stringify(data) });
  }

  deleteAiProvider(id: string): Promise<void> {
    return this.request(`/api/ai/providers/${id}`, { method: 'DELETE' });
  }

  aiChat(prompt: string): Promise<{ text: string }> {
    return this.request('/api/ai/chat', { method: 'POST', body: JSON.stringify({ prompt }) });
  }

  /** 上传图片/音频并调用后端 OCR/ASR。桌面端传 Blob；小程序传本地临时路径（走注入的 fileUploader）。 */
  async aiRecognize(kind: 'ocr' | 'asr', file: Blob | string, filename: string): Promise<{ markdown?: string; text?: string }> {
    const path = `/api/ai/${kind}`;
    if (typeof file === 'string') {
      const uploader = this.options.fileUploader;
      if (!uploader) throw new ApiError(-1, '当前环境不支持文件上传');
      try {
        const raw = await uploader(path, file, filename);
        const body = (await raw.json()) as ApiResponse<{ markdown?: string; text?: string }>;
        if (raw.status === 401) {
          this.options.onUnauthorized?.();
          throw new ApiError(401, '登录已失效，请重新登录（本地笔记不受影响）');
        }
        if (raw.status < 200 || raw.status >= 300) throw new ApiError(raw.status, `HTTP ${raw.status}`);
        if (body.code !== 0) throw new ApiError(body.code, body.message);
        return body.data;
      } catch (e) {
        if (e instanceof ApiError) throw e;
        throw new ApiError(-1, `无法连接后端服务（${this.base}）。请确认服务已启动，或在「左侧菜单 → 系统与管理 → 界面与服务」修改后端地址；${String(e)}`);
      }
    }
    const form = new FormData();
    form.append('file', file, filename);
    return this.request(path, { method: 'POST', body: form });
  }

  /**
   * 流式 AI 对话（第 9 周）：解析 SSE 的 delta 事件逐块回调，resolve 完整文本。
   * 桌面端用原生 fetch；小程序注入 streamFetcher。
   */
  async aiChatStream(req: AiChatStreamRequest, onDelta: (text: string) => void): Promise<string> {
    const path = '/api/ai/chat/stream';
    const token = this.options.getToken?.() ?? this.token;
    const headers: Record<string, string> = {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    };
    const payload = JSON.stringify(req);
    let rawText: string;

    if (this.options.streamFetcher) {
      const raw = await this.options.streamFetcher(path, req);
      if (raw.status === 401) {
        this.options.onUnauthorized?.();
        throw new ApiError(401, '登录已失效，请重新登录（本地笔记不受影响）');
      }
      if (raw.status < 200 || raw.status >= 300) throw new ApiError(raw.status, `HTTP ${raw.status}`);
      rawText = raw.body;
    } else {
      let response: Response;
      try {
        response = await fetch(`${this.base}${path}`, {
          method: 'POST', headers, body: payload,
        });
      } catch (e) {
        throw new ApiError(-1, `无法连接后端服务（${this.base}）。请确认服务已启动，或在「左侧菜单 → 系统与管理 → 界面与服务」修改后端地址；${String(e)}`);
      }
      if (response.status === 401) {
        this.options.onUnauthorized?.();
        throw new ApiError(401, '登录已失效，请重新登录（本地笔记不受影响）');
      }
      if (!response.ok) throw new ApiError(response.status, `HTTP ${response.status}`);
      if (!response.body) throw new ApiError(-1, '当前环境不支持流式响应');
      rawText = await readSse(response.body);
    }

    return parseSseDeltas(rawText, onDelta);
  }

  // ---- v1.2.0：AI 计量、加油包与支付闭环 ----

  aiQuota(): Promise<AiQuotaView> {
    return this.request('/api/billing/quota');
  }

  topupPacks(): Promise<TopupPack[]> {
    return this.request('/api/billing/packs');
  }

  topupOrders(): Promise<TopupOrderView[]> {
    return this.request('/api/billing/orders');
  }

  createTopupOrder(provider: string, packCode: string): Promise<TopupOrderView> {
    return this.request('/api/billing/orders', { method: 'POST', body: JSON.stringify({ provider, packCode }) });
  }

  mockPayOrder(orderId: string): Promise<TopupOrderView> {
    return this.request(`/api/billing/webhook/MOCK?orderId=${encodeURIComponent(orderId)}`);
  }

  // ---- v1.2.0：同步冲突可视化 ----

  listConflicts(): Promise<SyncConflictView[]> {
    return this.request('/api/sync/conflicts');
  }

  resolveConflict(id: string, resolution: ConflictResolution): Promise<SyncConflictView> {
    return this.request(`/api/sync/conflicts/${encodeURIComponent(id)}/resolve`, {
      method: 'POST', body: JSON.stringify({ resolution }),
    });
  }

  // ---- v1.2.0：多平台一键导入 ----

  importPreview(file: Blob, filename: string, source?: string): Promise<ImportPreview> {
    const form = new FormData();
    form.append('file', file, filename);
    return this.request(`/api/import/preview${source ? `?source=${encodeURIComponent(source)}` : ''}`,
      { method: 'POST', body: form });
  }

  importCommit(file: Blob, filename: string, source?: string): Promise<ImportCommitResult> {
    const form = new FormData();
    form.append('file', file, filename);
    return this.request(`/api/import/commit${source ? `?source=${encodeURIComponent(source)}` : ''}`,
      { method: 'POST', body: form });
  }

  // ---- v1.2.0：云端 MCP 端点 ----

  mcpEndpoint(): Promise<McpEndpointView> {
    return this.request('/api/mcp/endpoint');
  }

  // ---- v1.2.0：管理后台 Ops Dashboard ----

  opsOverview(): Promise<OpsOverview> {
    return this.request('/api/ops/overview');
  }

  opsUsers(keyword?: string): Promise<OpsUserView[]> {
    return this.request(`/api/ops/users${keyword ? `?keyword=${encodeURIComponent(keyword)}` : ''}`);
  }

  opsBan(userId: string, banned: boolean): Promise<void> {
    return this.request(`/api/ops/users/${encodeURIComponent(userId)}/ban`, {
      method: 'POST', body: JSON.stringify({ banned }),
    });
  }

  opsTopAi(): Promise<OpsUsageRank[]> {
    return this.request('/api/ops/top-ai');
  }

  opsAlerts(): Promise<OpsAlertItem[]> {
    return this.request('/api/ops/alerts');
  }

  opsLicenseEvents(): Promise<OpsLicenseEvent[]> {
    return this.request('/api/ops/license-events');
  }

  // ---- v1.3.0 合规与风控 ----
  moderationStatus(): Promise<ModerationStatus> {
    return this.request('/api/moderation/status');
  }

  moderationCheck(text: string, scene: string): Promise<ModerationResult> {
    return this.request('/api/moderation/check', { method: 'POST', body: JSON.stringify({ text, scene }) });
  }

  deleteAccount(password: string, confirm = 'DELETE'): Promise<AccountDeleteResult> {
    return this.request('/api/account', { method: 'DELETE', body: JSON.stringify({ password, confirm }) });
  }

  // ---- v1.3.0 发布工作流 ----
  publishWorkflow(): Promise<PublishWorkflowView> {
    return this.request('/api/publish/workflow');
  }

  publishCheck(title: string, markdown: string, platform: string): Promise<PublishCheckItem[]> {
    return this.request('/api/publish/check', { method: 'POST', body: JSON.stringify({ title, markdown, platform }) });
  }
}

/** 从 ReadableStream 读取完整 SSE 文本。 */
async function readSse(body: ReadableStream<Uint8Array>): Promise<string> {
  const reader = body.getReader();
  const decoder = new TextDecoder('utf-8');
  let text = '';
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    text += decoder.decode(value, { stream: true });
  }
  return text;
}

/** 解析 SSE data 帧：delta 增量回调，done 事件取完整文本。 */
function parseSseDeltas(raw: string, onDelta: (text: string) => void): string {
  const full = new StringBuilder();
  for (const block of raw.split(/\r?\n\r?\n/)) {
    let event = 'message';
    let data = '';
    for (const line of block.split(/\r?\n/)) {
      if (line.startsWith('event:')) event = line.slice(6).trim();
      else if (line.startsWith('data:')) data += line.slice(5).trim();
    }
    if (!data) continue;
    let value = data;
    // 后端 delta 为纯文本；仅当数据本身是 JSON 字符串字面量时才解析
    if (data.startsWith('"')) {
      try { value = JSON.parse(data) as string; } catch { /* 保留原始字符串 */ }
    }
    if (event === 'delta') {
      full.append(value);
      onDelta(value);
    } else if (event === 'error') {
      throw new ApiError(-1, value);
    }
    // done 事件携带完整文本，但用 delta 累积值即可，避免重复
  }
  return full.toString();
}

/** 轻量字符串累加器，避免逐块 concat。 */
class StringBuilder {
  private parts: string[] = [];
  append(value: string): void { this.parts.push(value); }
  toString(): string { return this.parts.join(''); }
}

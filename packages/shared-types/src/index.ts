/** 用户基础信息 */
export interface User {
  id: string;
  username: string;
  email?: string;
  plan: 'FREE' | 'PRO';
  quotaUsed: number;
  quotaTotal: number;
  createdAt: string;
}

/** 笔记实体（对应 t_note） */
export interface Note {
  id: string;
  userId: string;
  title: string;
  contentMd: string;
  folderId: string | null;
  tags: string[];
  version: number;
  contentHash: string;
  isDeleted: boolean;
  createdAt: string;
  updatedAt: string;
}

/** 笔记目录（本地目录树，桌面端第 2 周引入） */
export interface Folder {
  id: string;
  name: string;
  parentId: string | null;
  createdAt: string;
}

/** 同步配置（对应 t_sync_config） */
export interface SyncConfig {
  userId: string;
  providerType: 'GITHUB' | 'GITEE' | 'GITLAB' | 'S3' | 'DB';
  encryptedConfigJson: string;
  lastSyncCursor: string | null;
  enabled: boolean;
}

/** AI 提供者配置（对应 t_ai_provider_config） */
export interface AiProviderConfig {
  userId: string;
  capability: 'LLM' | 'OCR' | 'ASR';
  baseUrl: string;
  encryptedApiKey: string;
  modelName: string;
  isDefault: boolean;
}

/** 分享页（对应 t_share_page） */
export interface SharePage {
  shareId: string;
  noteId: string;
  accessType: 'PUBLIC' | 'PASSWORD';
  expireAt: string | null;
}

/** 评论（对应 t_comment，支持楼中楼） */
export interface Comment {
  id: string;
  shareId: string;
  parentId: string | null;
  userId: string;
  content: string;
  createdAt: string;
}

/** 同步变更项 */
export interface SyncChange {
  noteId: string;
  op: 'UPSERT' | 'DELETE';
  note?: Note;
  version: number;
  updatedAt: string;
}

/** 同步网关状态 */
export interface SyncStatus {
  providerType: string;
  enabled: boolean;
  connected: boolean;
  message: string;
}

/** 同步提供者视图（第 8 周）：不含任何密钥 */
export interface SyncProviderInfo {
  type: string;
  configured: boolean;
  connected: boolean;
  active: boolean;
  message: string;
}

/** 远程连接诊断结果：含具体原因、修复建议与检测目标（已脱敏） */
export interface SyncTestResult {
  provider: string;
  ok: boolean;
  message: string;
  detail: string;
  hint: string;
  endpoint: string;
}

/** 远程同步配置单源视图：仅含脱敏的令牌提示，不含明文凭据 */
export interface SyncProviderConfigView {
  repo?: string;
  project?: string;
  branch?: string;
  apiRoot?: string;
  endpoint?: string;
  region?: string;
  bucket?: string;
  accessKey?: string;
  url?: string;
  username?: string;
  hasToken: boolean;
  tokenHint: string;
}

/** 远程同步配置视图（Gitee / GitHub / GitLab / S3 / WebDAV） */
export interface SyncConfigView {
  provider: string;
  /** DB=用户已保存配置；ENV=仅使用服务端环境变量默认值 */
  source: 'DB' | 'ENV';
  github: SyncProviderConfigView;
  gitee: SyncProviderConfigView;
  gitlab: SyncProviderConfigView;
  s3: SyncProviderConfigView;
  webdav: SyncProviderConfigView;
}

/** 远程同步配置输入；token 留空表示保留已保存的令牌 */
export interface SyncProviderConfigInput {
  repo?: string;
  project?: string;
  branch?: string;
  apiRoot?: string;
  token?: string;
  endpoint?: string;
  region?: string;
  bucket?: string;
  accessKey?: string;
  secretKey?: string;
  url?: string;
  username?: string;
  password?: string;
}

export interface SyncConfigSaveRequest {
  provider: string;
  github?: SyncProviderConfigInput;
  gitee?: SyncProviderConfigInput;
  gitlab?: SyncProviderConfigInput;
  s3?: SyncProviderConfigInput;
  webdav?: SyncProviderConfigInput;
}

/** 增量拉取结果 */
export interface SyncPullResult {
  cursor: string;
  changes: SyncChange[];
  /** 本次检测到的待处理冲突数量 */
  conflicts: number;
  /** 待用户三选一的冲突明细（v1.2.0） */
  conflictItems?: SyncConflictView[];
}

/** 增量推送结果 */
export interface SyncPushResult {
  cursor: string;
  applied: number;
  /** 因服务端版本较新而被拒绝的变更数，需重新拉取（第 4 周） */
  rejected: number;
}

/** AI 提供者视图（第 6 周）：不含密文与明文 Key */
export interface AiProviderView {
  id: string;
  capability: 'LLM' | 'OCR' | 'ASR';
  baseUrl: string;
  modelName: string;
  isDefault: boolean;
  configured: boolean;
}

/** 保存 BYOK 配置请求；apiKey 仅此一次明文传输，落库加密 */
export interface AiProviderSaveRequest {
  capability: 'LLM' | 'OCR' | 'ASR';
  baseUrl: string;
  apiKey: string;
  modelName: string;
  isDefault?: boolean;
}

/** AI 对话场景（第 9 周）：不同场景注入不同 system prompt */
export type AiChatScene = 'GENERAL' | 'SUMMARY' | 'EXPAND' | 'POLISH' | 'TRANSLATE';

/** 流式对话请求 */
export interface AiChatStreamRequest {
  prompt: string;
  scene?: AiChatScene;
  /** 指定模型配置 id；空则用默认 LLM */
  providerId?: string;
}

/** 知识库检索命中项（第 10 周） */
export interface KnowledgeHit {
  noteId: string;
  title: string;
  excerpt: string;
  score: number;
}

/** 知识库问答结果：answer 中的 [n] 对应 sources[n-1] */
export interface KnowledgeAskResult {
  answer: string;
  sources: KnowledgeHit[];
}

/** Agent 工作流配置（第 12 周，对应 t_agent_config） */
export interface AgentConfig {
  id?: string;
  name: string;
  systemPrompt: string;
  scene?: string;
  autoTag: boolean;
  weeklyReport: boolean;
  weeklyCron?: string;
  enabled: boolean;
  createdAt?: string;
}

/** 双轨计费视图（第 12 周） */
export interface BillingView {
  mode: 'AUTO' | 'BYOK' | 'HOSTED';
  effectiveMode: 'BYOK' | 'HOSTED';
  quotaUsed: number;
  quotaTotal: number;
  hostedEnabled: boolean;
}

/** AI API 调用日志（第 12 周） */
export interface ApiCallLog {
  id: string;
  capability: string;
  billingMode: string;
  model: string;
  tokensIn: number;
  tokensOut: number;
  latencyMs: number;
  success: boolean;
  errorMsg: string | null;
  createdAt: string;
}

/** 多平台发布草稿（第 14 周） */
export interface PublishDraft {
  id: string;
  noteId: string | null;
  platform: 'wechat' | 'zhihu' | 'juejin' | 'csdn';
  title: string;
  markdown: string;
  html: string;
  status: 'DRAFT' | 'PUBLISHED';
  createdAt: string;
}

/** 分享链接视图（第 13 周） */
export interface ShareLink {
  shareId: string;
  userId: string;
  noteId: string;
  accessType: 'PUBLIC' | 'PASSWORD';
  expireAt: string | null;
  createdAt?: string;
}

/** 公开分享的只读笔记（第 13 周） */
export interface SharedNoteView {
  title: string;
  contentMd: string;
  updatedAt: string;
  accessType: 'PUBLIC' | 'PASSWORD';
  passwordProtected: boolean;
}

/** 评论（第 13 周，支持楼中楼）：复用上方 Comment 结构 */
export interface ShareComment {
  id: string;
  shareId: string;
  parentId: string | null;
  userId: string | null;
  content: string;
  author: string;
  createdAt: string;
}

/** 通知（第 13 周） */
export interface NotificationView {
  id: string;
  userId: string;
  type: 'COMMENT' | 'REPLY';
  content: string;
  refId: string;
  isRead: boolean;
  createdAt: string;
}

/** 服务端版本信息（第 16 周：客户端启动更新检查） */
export interface VersionInfo {
  version: string;
  releaseUrl: string;
  notes: string;
}

/** 统一 API 响应包装 */
export interface ApiResponse<T> {
  code: number;
  message: string;
  data: T;
  timestamp: number;
}

/** 邮件通道状态：未启用时注册无需邮箱验证码 */
export interface MailStatus {
  mailEnabled: boolean;
}

/** 邮箱注册请求（邮箱为登录账号，昵称可选；邮件通道启用时 code 必填） */
export interface RegisterRequest {
  email: string;
  password: string;
  username?: string;
  code?: string;
}

/** 登录请求：account 为邮箱或用户名，username 保留兼容旧客户端；code 可免密登录 */
export interface LoginRequest {
  account?: string;
  username?: string;
  password?: string;
  code?: string;
}

/** 登录响应 */
export interface LoginResponse {
  token: string;
  tokenType: string;
  expiresIn: number;
  user: User;
}

/** 配对码生成响应（桌面端，需 JWT） */
export interface PairingCodeResp {
  code: string;
  expiresAt: number;
  ttlMinutes: number;
}

/** 配对码领取响应（手机端，免登录） */
export interface PairingClaimResp {
  pairingToken: string;
  serverUrl: string;
  expiresInMinutes: number;
}

/** 配对状态响应（桌面端轮询） */
export interface PairingStatusResp {
  claimed: boolean;
}

/** 当前登录用户个人信息视图 */
export interface UserProfile {
  id: string;
  username: string;
  email: string;
  plan: 'FREE' | 'PRO';
  planType?: PlanType;
  expireAt?: string | null;
  /** 权益配额：最大可绑定桌面端数量 */
  quota?: number;
  quotaUsed: number;
  quotaTotal: number;
}

/** 授权与权益方案 */
export type PlanType = 'FREE' | 'PRO' | 'CLOUD';

export interface LicenseKeyView {
  id: string;
  codeHint: string;
  planType: PlanType;
  durationDays: number;
  quota: number;
  batch: string | null;
  status: 'UNUSED' | 'USED' | 'REVOKED';
  activatedBy: string | null;
  activatedAt: string | null;
  expiresAt: string | null;
  createdAt: string | null;
}

export interface LicenseKeyBatchReq {
  count: number;
  planType?: PlanType;
  durationDays?: number;
  quota?: number;
  batch?: string;
}

export interface LicenseKeyImportReq {
  codes: string[];
  planType?: PlanType;
  durationDays?: number;
  quota?: number;
  batch?: string;
}

export interface LicenseKeyBatchResp {
  keys: LicenseKeyView[];
  /** 明文兑换码，仅生成/导入时返回一次 */
  codes: string[];
}

export interface LicenseDeviceView {
  id: string;
  deviceName: string | null;
  deviceFingerprint: string;
  lastSeenAt: string | null;
  createdAt: string | null;
  current: boolean;
}

/** 免费放量三档权益码 */
export type FreePlanCode = 'FREE_BASE' | 'CLAUDE_TRIAL' | 'FREE_PRO';
export type FreeBatchCode = 'FREE-BASE' | 'CLAUDE-TRIAL' | 'FREE-PRO';
export type TelemetryEventName =
  | 'app_start'
  | 'license_activated'
  | 'sync_result'
  | 'clip_result'
  | 'publish_result'
  | 'mcp_call';

export interface LicenseClaimReq {
  email: string;
  nickname?: string;
  scene?: string;
  primaryClient?: string;
  batchCode: FreeBatchCode;
}

export interface LicenseClaimResp {
  key: string;
  claimId: string;
  batchCode: FreeBatchCode;
  planCode: FreePlanCode;
  durationDays: number;
  expiresAt: string | null;
  idempotent: boolean;
}

export interface TelemetryEventInput {
  event: TelemetryEventName;
  durationMs?: number;
  errorCode?: string;
  appVersion?: string;
  platform?: 'desktop' | 'miniprogram' | 'web-clipper' | 'h5';
  planCode?: FreePlanCode | PlanType;
}

export interface TelemetryBatchReq {
  anonymousId?: string;
  events: TelemetryEventInput[];
}

export interface TelemetryBatchResp {
  accepted: number;
  retainedDays: number;
}

export interface LicenseStatusView {
  planType: PlanType;
  planCode?: FreePlanCode | PlanType | null;
  expireAt: string | null;
  quota: number;
  active: boolean;
  /** RSA 签名的激活凭证，客户端验签后支持 30 天离线宽限 */
  credential: string | null;
  offlineGraceDays: number;
  devices: LicenseDeviceView[];
  admin: boolean;
}

export interface ActivateLicenseReq {
  key: string;
  deviceFingerprint: string;
  deviceName?: string;
}

export interface AttachmentView {
  id: string;
  filename: string;
  contentType: string | null;
  size: number;
  objectKey: string | null;
  url: string;
  createdAt: string | null;
}

export interface DiagnosticReportReq {
  level?: 'ERROR' | 'WARN' | 'INFO';
  channel?: string;
  appVersion?: string;
  errorType?: string;
  message?: string;
  stack?: string;
}

/** 个人信息修改请求（昵称与密码可单独或同时提交） */
export interface ProfileUpdateRequest {
  username?: string;
  currentPassword?: string;
  newPassword?: string;
}

/** 本地文件保存配置 */
export interface LocalFileConfig {
  defaultDirectory: string;
  lastFilePath: string | null;
}

/** 单篇笔记保存结果 */
export interface LocalFileSaveResult {
  filePath: string;
  directory: string;
  fileName: string;
  savedAt: string;
}

/** 批量导出结果 */
export interface LocalFileExportResult {
  directory: string;
  count: number;
  files: string[];
  zip?: string | null;
}

/** 打开所在目录结果 */
export interface LocalFileRevealResult {
  ok: boolean;
  filePath: string;
  directory: string;
}

/** 分页查询 */
export interface PageResult<T> {
  items: T[];
  total: number;
  page: number;
  size: number;
}

/** 外部 AI 工具个人访问令牌（PAT） */
export type ExternalToolId = 'workbuddy' | 'doubao' | 'qwen' | 'cursor' | 'claude' | 'custom';
export type TokenScope = 'read' | 'write' | 'knowledge_ask';

export interface AccessTokenView {
  id: string;
  name: string;
  client: ExternalToolId;
  prefix: string;
  scopes: TokenScope[];
  expiresAt: string | null;
  folderScope: string | null;
  lastUsedAt: string | null;
  createdAt: string | null;
  revokedAt?: string | null;
}

export interface AccessTokenCreateReq {
  name: string;
  client: ExternalToolId;
  scopes: TokenScope[];
  expiresInDays?: number;
  folderScope?: string;
}

export interface AccessTokenCreateResp extends AccessTokenView {
  /** 明文令牌，仅创建时返回一次 */
  token: string;
}

/** MCP / HTTP 工具调用结果 */
export interface ToolCallResult {
  content: Array<{ type: string; text: string }>;
  isError: boolean;
}

/** v1.2.0 AI 计量与加油包 */
export interface AiQuotaView {
  planType: string;
  billingMode: string;
  dailyTokens: number;
  dailyTokenLimit: number;
  monthlyTokens: number;
  monthlyTokenLimit: number;
  ocrPages: number;
  ocrPageLimit: number;
  asrSeconds: number;
  asrSecondLimit: number;
  packQuotaTotal: number;
  packQuotaUsed: number;
  packQuotaRemaining: number;
  exceeded: boolean;
}

export interface TopupPack {
  code: string;
  name: string;
  amountCents: number;
  quotaTokens: number;
  plan: string | null;
  durationDays: number;
  description: string;
}

export interface TopupOrderView {
  id: string;
  userId: string;
  provider: string;
  packCode: string;
  packName: string;
  amountCents: number;
  quotaTokens: number;
  status: string;
  payUrl: string;
  externalId: string | null;
  paidAt: string | null;
  createdAt: string | null;
}

/** v1.2.0 同步冲突可视化 */
export interface SyncConflictView {
  id: string;
  noteId: string;
  provider: string | null;
  localTitle: string | null;
  localContentMd: string | null;
  localUpdatedAt: string | null;
  remoteTitle: string | null;
  remoteContentMd: string | null;
  remoteUpdatedAt: string | null;
  status: string;
  resolution: string | null;
  createdAt: string | null;
}

export type ConflictResolution = 'KEEP_LOCAL' | 'KEEP_REMOTE' | 'SAVE_COPY';

/** v1.2.0 多平台一键导入 */
export interface ImportPreview {
  source: string;
  totalNotes: number;
  totalAttachments: number;
  sampleTitles: string[];
  attachmentNames: string[];
}

export interface ImportCommitResult {
  noteIds?: string[];
  source: string;
  imported: number;
  attachments: number;
  skipped: number;
  titles: string[];
}

/** v1.2.0 云端 MCP 端点 */
export interface McpEndpointView {
  sseUrl: string;
  httpUrl: string;
  enabled: boolean;
  planType: string;
}

/** v1.2.0 管理后台 Ops Dashboard */
export interface OpsOverview {
  totalUsers: number;
  bannedUsers: number;
  activeDevices: number;
  activatedLicenses: number;
  unusedLicenses: number;
  aiCallsToday: number;
  aiTokensToday: number;
  aiFailures24h: number;
  diagnosticAlerts24h: number;
  paidOrders: number;
  topAiUsers: OpsUsageRank[];
  alerts: OpsAlertItem[];
}

export interface OpsUsageRank {
  userId: string;
  username: string;
  email: string | null;
  planType: string | null;
  tokens: number;
  ocrPages: number;
  asrSeconds: number;
}

export interface OpsAlertItem {
  type: string;
  source: string;
  message: string | null;
  count: number;
  lastSeenAt: string | null;
}

export interface OpsUserView {
  id: string;
  username: string;
  email: string | null;
  planType: string | null;
  expireAt: string | null;
  quota: number | null;
  quotaUsed: number | null;
  quotaTotal: number | null;
  devices: number;
  tokens30d: number;
  banned: boolean;
  createdAt: string | null;
}

export interface OpsLicenseEvent {
  type: string;
  codeHint: string | null;
  planType: string | null;
  userId: string | null;
  deviceName: string | null;
  deviceFingerprint: string | null;
  at: string | null;
}

// v1.3.0：合规与风控
export interface ModerationStatus {
  provider: 'LOCAL' | 'WECHAT' | 'NONE' | string;
  enabled: boolean;
  scenes: string[];
}

export interface ModerationResult {
  passed: boolean;
  provider: string;
  label: string | null;
  reason: string | null;
}

export type AccountDeleteResult = Record<string, number | string>;

// v1.3.0：多平台发布工作流
export interface PublishCheckItem {
  code: string;
  label: string;
  passed: boolean;
  hint: string;
}

export interface PublishPlatformGuide {
  platform: string;
  name: string;
  draftUrl: string;
  steps: string[];
  limits: string;
}

export interface PublishWorkflowView {
  checks: PublishCheckItem[];
  guides: PublishPlatformGuide[];
  moderation: ModerationStatus;
}

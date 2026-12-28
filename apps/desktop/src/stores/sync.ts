import { computed, ref } from 'vue';
import { ApiClient, ApiError } from '@vaultflow/api-sdk';
import type { LoginResponse, ProfileUpdateRequest, SyncChange, SyncConfigSaveRequest, SyncConfigView, SyncProviderInfo, SyncStatus, SyncTestResult, User, UserProfile } from '@vaultflow/shared-types';
import { useNoteStore } from './notes';
import { getApiBaseUrl } from '../apiBase';
import { track } from '../telemetry';

/**
 * 桌面端同步协调（第 3 周）：登录后按游标增量拉取，本地改动批量防抖推送。
 * Token 与游标保存在本地；服务端凭据不进入客户端。
 */
const TOKEN_KEY = 'workbench.token.v1';
const CURSOR_KEY = 'workbench.sync.cursor.v1';
const ACCOUNT_KEY = 'vaultflow.account.v1';
const USER_KEY = 'vaultflow.user.v1';

const noteStore = useNoteStore();
const token = ref<string | null>(localStorage.getItem(TOKEN_KEY));
const account = ref<string>(localStorage.getItem(ACCOUNT_KEY) ?? localStorage.getItem('workbench.username.v1') ?? '');
const username = ref<string>(localStorage.getItem('workbench.username.v1') ?? '');
const password = ref('');
const verificationCode = ref('');
const currentUser = ref<Partial<UserProfile> | Pick<User, 'id' | 'username' | 'email' | 'plan'> | null>(null);
const profile = ref<UserProfile | null>(null);
try {
  const raw = localStorage.getItem(USER_KEY);
  if (raw) currentUser.value = JSON.parse(raw);
} catch { /* 忽略损坏缓存 */ }
const cursor = ref<string>(localStorage.getItem(CURSOR_KEY) ?? '0');
const status = ref<SyncStatus | null>(null);
/** 第 8 周：全部同步提供者及配置/连通状态 */
const providers = ref<SyncProviderInfo[]>([]);
const syncing = ref(false);
const message = ref('');
/** 同步健康度：idle / ok / error，供状态指示器着色（第 4 周） */
const health = ref<'idle' | 'ok' | 'error'>('idle');
const lastSyncAt = ref<string | null>(localStorage.getItem('vaultflow.sync.lastSyncAt.v1'));
/** 本地模式：未登录也可使用本地笔记，登录页可随时再进入 */
const localMode = ref(false);
/** null=尚未探测；false=服务端未配置 SMTP，注册时可免验证码 */
const mailEnabled = ref<boolean | null>(null);
let retryCount = 0;

const api = new ApiClient({
  baseUrl: () => getApiBaseUrl(),
  getToken: () => token.value,
  // 服务端重启或数据重置后旧令牌失效：自动清理本地登录态，提示重新登录，本地笔记不受影响
  onUnauthorized: () => {
    if (token.value) {
      logout();
      message.value = '登录已失效，请重新登录（本地笔记不受影响）';
    }
  },
});

const loggedIn = computed(() => Boolean(token.value));
/** 远程同步是否已配置：未配置时只读本地笔记，不触发拉取/推送 */
const remoteConfigured = computed(() => status.value?.enabled === true);
const statusLabel = computed(() => {
  if (!status.value?.enabled) return '同步未配置';
  if (syncing.value) return '同步中…';
  return status.value.connected ? '远端已连接' : '远端连接失败';
});

let pushTimer: ReturnType<typeof setTimeout> | null = null;
const pending = new Map<string, 'UPSERT' | 'DELETE'>();

function errorText(error: unknown): string {
  return error instanceof ApiError ? error.message : String(error);
}

function storeToken(value: string | null): void {
  token.value = value;
  if (value) localStorage.setItem(TOKEN_KEY, value);
  else localStorage.removeItem(TOKEN_KEY);
}

function storeCursor(value: string): void {
  cursor.value = value || '0';
  localStorage.setItem(CURSOR_KEY, cursor.value);
}

function markSynced(): void {
  retryCount = 0;
  health.value = 'ok';
  lastSyncAt.value = new Date().toISOString();
  localStorage.setItem('vaultflow.sync.lastSyncAt.v1', lastSyncAt.value);
}

function markFailed(error: unknown, action: string): void {
  retryCount += 1;
  health.value = 'error';
  message.value = `${action}失败（第 ${retryCount} 次）：${errorText(error)}`;
}

async function loadStatus(): Promise<SyncStatus | null> {
  try {
    status.value = await api.syncStatus();
    return status.value;
  } catch {
    // 本地优先：后端未启动时静默降级为离线态，不打扰登录与写作
    status.value = null;
    return null;
  }
}

/** 触发同步前确认远程已配置，避免未配置时产生拉取/推送报错。 */
async function ensureRemoteConfigured(): Promise<boolean> {
  if (status.value !== null && !remoteConfigured.value) return false;
  if (remoteConfigured.value) return true;
  await loadStatus();
  return remoteConfigured.value;
}

/** 加载同步提供者列表（设置面板展示各 provider 配置与连通状态）。 */
async function loadProviders(): Promise<void> {
  try {
    providers.value = await api.listSyncProviders();
  } catch {
    // 离线静默降级
  }
}

/** 切换当前生效的同步提供者（仅服务端内存态）。 */
async function switchProvider(type: string): Promise<void> {
  try {
    status.value = await api.switchSyncProvider(type);
    message.value = `已切换同步源为 ${type}`;
    await loadProviders();
    await loadStatus();
  } catch (error) {
    message.value = `切换失败：${errorText(error)}`;
  }
}

/** 对指定 provider 做连通性测试。 */
async function testProvider(type: string): Promise<void> {
  try {
    const ok = await api.testSyncProvider(type);
    message.value = `${type} ${ok ? '连接正常' : '连接失败'}`;
    await loadProviders();
  } catch (error) {
    message.value = `${type} 测试失败：${errorText(error)}`;
  }
}

function getSyncConfig(): Promise<SyncConfigView> {
  return api.getSyncConfig();
}

function saveSyncConfig(data: SyncConfigSaveRequest): Promise<SyncConfigView> {
  return api.saveSyncConfig(data);
}

function resetSyncConfig(): Promise<void> {
  return api.resetSyncConfig();
}

function testSyncProvider(type: string): Promise<boolean> {
  return api.testSyncProvider(type);
}

function diagnoseSyncProvider(type: string): Promise<SyncTestResult> {
  return api.diagnoseSyncProvider(type);
}

function cacheUser(user: Partial<UserProfile> | null): void {
  currentUser.value = user;
  if (user?.username) {
    username.value = user.username;
    localStorage.setItem('workbench.username.v1', user.username);
  }
  if (user) localStorage.setItem(USER_KEY, JSON.stringify(user));
  else localStorage.removeItem(USER_KEY);
}

function applyAuth(result: LoginResponse, display: string): void {
  storeToken(result.token);
  account.value = display;
  cacheUser(result.user ?? null);
  if (!username.value) username.value = display;
  localStorage.setItem(ACCOUNT_KEY, display);
  password.value = '';
  verificationCode.value = '';
  localMode.value = false;
  message.value = '登录成功';
  void loadStatus().then((current) => {
    if (current?.enabled === false) {
      message.value = '登录成功；尚未开启云同步，笔记仍离线可用 · 存在本机（可在「设置 → 云同步与备份」开启）';
      return;
    }
    void pull();
  });
}

/** 从服务端读取个人信息（设置弹窗打开时同步最新昵称/额度）。 */
async function loadProfile(): Promise<UserProfile | null> {
  if (!token.value) {
    profile.value = null;
    return null;
  }
  try {
    profile.value = await api.profile();
    cacheUser(profile.value);
    return profile.value;
  } catch {
    return profile.value ?? currentUser.value as UserProfile | null;
  }
}

/** 修改昵称与/或密码，成功后立即替换本地 JWT 与个人缓存。 */
async function saveProfile(data: ProfileUpdateRequest): Promise<void> {
  const result = await api.updateProfile(data);
  storeToken(result.token);
  account.value = result.user?.email ?? account.value;
  cacheUser(result.user ?? null);
  await loadProfile();
  message.value = '个人信息已更新';
}

/** 探测邮件通道是否可用，供注册表单决定是否要求验证码。 */
async function loadMailStatus(): Promise<boolean | null> {
  try {
    const result = await api.mailStatus();
    mailEnabled.value = Boolean(result.mailEnabled);
  } catch {
    mailEnabled.value = null;
  }
  return mailEnabled.value;
}

/** 发送邮箱验证码；成功返回 true，失败写入 message。 */
async function sendVerificationCode(): Promise<boolean> {
  const email = account.value.trim();
  if (!email || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    message.value = '请输入有效的邮箱地址';
    return false;
  }
  try {
    await api.sendCode(email);
    message.value = '验证码已发送，请查收邮件（10 分钟内有效）';
    return true;
  } catch (error) {
    message.value = `验证码发送失败：${errorText(error)}`;
    return false;
  }
}

async function login(): Promise<void> {
  const email = account.value.trim();
  const code = verificationCode.value.trim();
  if (!email) {
    message.value = '请输入邮箱';
    return;
  }
  if (!code && !password.value) {
    message.value = '请输入密码或邮箱验证码';
    return;
  }
  try {
    const result = await api.login({ account: email, password: password.value || undefined, code: code || undefined });
    applyAuth(result, email);
  } catch (error) {
    message.value = `登录失败：${errorText(error)}`;
  }
}

async function register(nickname = ''): Promise<void> {
  const email = account.value.trim();
  const code = verificationCode.value.trim();
  if (!email || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    message.value = '请输入有效的邮箱地址';
    return;
  }
  if (!code && mailEnabled.value !== false) {
    message.value = '请输入邮箱验证码';
    return;
  }
  if (password.value.length < 6) {
    message.value = '密码至少需要 6 位';
    return;
  }
  try {
    const result = await api.register({
      email, password: password.value, username: nickname.trim() || undefined, code: code || undefined,
    });
    applyAuth(result, email);
  } catch (error) {
    message.value = `注册失败：${errorText(error)}`;
  }
}

function enterLocalMode(): void {
  localMode.value = true;
  message.value = '已以本地模式进入，笔记仅保存在本机';
}

function logout(): void {
  storeToken(null);
  currentUser.value = null;
  profile.value = null;
  localStorage.removeItem(USER_KEY);
  localMode.value = false;
  if (pushTimer) clearTimeout(pushTimer);
  pushTimer = null;
  pending.clear();
  message.value = '已退出登录，笔记仍保存在本地';
}

async function pull(): Promise<void> {
  if (!token.value) return;
  if (!(await ensureRemoteConfigured())) return;
  syncing.value = true;
  try {
    const result = await api.pullNotes(cursor.value);
    for (const change of result.changes) {
      if (change.op === 'DELETE') {
        noteStore.markDeletedFromSync(change.noteId, change.updatedAt);
      } else if (change.note) {
        noteStore.upsertFromSync(change.note);
      }
    }
    storeCursor(result.cursor);
    markSynced();
    const parts = [`已拉取 ${result.changes.length} 篇笔记`];
    if (result.conflicts > 0) parts.push(`生成 ${result.conflicts} 份冲突副本（标题带「冲突副本」标记）`);
    message.value = parts.join('；');
  } catch (error) {
    markFailed(error, '拉取');
  } finally {
    syncing.value = false;
  }
}

function schedulePush(noteId: string, op: 'UPSERT' | 'DELETE' = 'UPSERT'): void {
  if (!token.value) return;
  pending.set(noteId, op);
  if (pushTimer) clearTimeout(pushTimer);
  pushTimer = setTimeout(() => void flushPush(), 1000);
}

async function flushPush(): Promise<void> {
  pushTimer = null;
  if (!token.value || pending.size === 0) return;
  if (!(await ensureRemoteConfigured())) return;
  const queued = [...pending.entries()];
  pending.clear();
  const changes: SyncChange[] = queued.map(([noteId, op]) => {
    const note = noteStore.notes.value.find((item) => item.id === noteId);
    if (op === 'DELETE' || !note) {
      return {
        noteId,
        op: 'DELETE' as const,
        version: note?.version ?? 0,
        updatedAt: note?.updatedAt ?? new Date().toISOString(),
      };
    }
    return {
      noteId,
      op: 'UPSERT' as const,
      note: { ...note },
      version: note.version,
      updatedAt: note.updatedAt,
    };
  });

  syncing.value = true;
  try {
    const result = await api.pushNotes(changes);
    storeCursor(result.cursor);
    markSynced();
    const parts = [`已推送 ${result.applied} 篇笔记`];
    if (result.rejected > 0) parts.push(`${result.rejected} 篇因远端较新被拒绝，正在重新拉取`);
    message.value = parts.join('；');
    if (result.rejected > 0) {
      // 服务端版本更时尚未写入远端：本地改动保留，重拉后由用户决定，不丢数据
      await pull();
    }
  } catch (error) {
    markFailed(error, '推送');
    for (const [noteId, op] of queued) pending.set(noteId, op);
    if (pushTimer) clearTimeout(pushTimer);
    pushTimer = setTimeout(() => void flushPush(), 3000);
  } finally {
    syncing.value = false;
  }
}

async function syncNow(): Promise<void> {
  if (!(await ensureRemoteConfigured())) {
    message.value = '尚未开启云同步，笔记仍离线可用 · 存在本机；可在「设置 → 云同步与备份」中开启';
    return;
  }
  const started = Date.now();
  try {
    await flushPush();
    await pull();
    await loadStatus();
    track('sync_result', { durationMs: Date.now() - started });
  } catch (e) {
    track('sync_result', { durationMs: Date.now() - started, errorCode: 'SYNC_FAILED' });
    throw e;
  }
}

export function useSyncStore() {
  return {
    token,
    account,
    username,
    password,
    verificationCode,
    currentUser,
    profile,
    status,
    providers,
    syncing,
    message,
    cursor,
    health,
    lastSyncAt,
    loggedIn,
    localMode,
    remoteConfigured,
    statusLabel,
    loadStatus,
    loadProviders,
    switchProvider,
    testProvider,
    getSyncConfig,
    saveSyncConfig,
    resetSyncConfig,
    testSyncProvider,
    diagnoseSyncProvider,
    login,
    register,
    sendVerificationCode,
    mailEnabled,
    loadMailStatus,
    loadProfile,
    saveProfile,
    enterLocalMode,
    logout,
    pull,
    schedulePush,
    flushPush,
    syncNow,
  };
}

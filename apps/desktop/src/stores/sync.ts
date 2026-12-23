import { computed, ref } from 'vue';
import { ApiClient, ApiError } from '@vaultflow/api-sdk';
import type { LoginResponse, SyncChange, SyncConfigSaveRequest, SyncConfigView, SyncProviderInfo, SyncStatus, User } from '@vaultflow/shared-types';
import { useNoteStore } from './notes';

/**
 * 桌面端同步协调（第 3 周）：登录后按游标增量拉取，本地改动批量防抖推送。
 * Token 与游标保存在本地；服务端凭据不进入客户端。
 */
const TOKEN_KEY = 'workbench.token.v1';
const CURSOR_KEY = 'workbench.sync.cursor.v1';
const ACCOUNT_KEY = 'vaultflow.account.v1';
const USER_KEY = 'vaultflow.user.v1';
const DEFAULT_BASE_URL = 'http://localhost:8080';

const noteStore = useNoteStore();
const token = ref<string | null>(localStorage.getItem(TOKEN_KEY));
const account = ref<string>(localStorage.getItem(ACCOUNT_KEY) ?? localStorage.getItem('workbench.username.v1') ?? '');
const username = ref<string>(localStorage.getItem('workbench.username.v1') ?? '');
const password = ref('');
const verificationCode = ref('');
const currentUser = ref<Pick<User, 'id' | 'username' | 'email' | 'plan'> | null>(null);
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
let retryCount = 0;

const api = new ApiClient({
  baseUrl: DEFAULT_BASE_URL,
  getToken: () => token.value,
});

const loggedIn = computed(() => Boolean(token.value));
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

async function loadStatus(): Promise<void> {
  try {
    status.value = await api.syncStatus();
  } catch (error) {
    message.value = `状态获取失败：${errorText(error)}`;
  }
}

/** 加载同步提供者列表（设置面板展示各 provider 配置与连通状态）。 */
async function loadProviders(): Promise<void> {
  try {
    providers.value = await api.listSyncProviders();
  } catch (error) {
    message.value = `提供者列表获取失败：${errorText(error)}`;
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

function applyAuth(result: LoginResponse, display: string): void {
  storeToken(result.token);
  account.value = display;
  username.value = result.user?.username ?? display;
  currentUser.value = result.user ?? null;
  localStorage.setItem(ACCOUNT_KEY, display);
  localStorage.setItem('workbench.username.v1', username.value);
  localStorage.setItem(USER_KEY, JSON.stringify(result.user ?? {}));
  password.value = '';
  verificationCode.value = '';
  localMode.value = false;
  message.value = '登录成功，已连接同步服务';
  void loadStatus();
  void pull();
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
  if (!code) {
    message.value = '请输入邮箱验证码';
    return;
  }
  if (password.value.length < 6) {
    message.value = '密码至少需要 6 位';
    return;
  }
  try {
    const result = await api.register({
      email, password: password.value, username: nickname.trim() || undefined, code,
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
  localStorage.removeItem(USER_KEY);
  localMode.value = false;
  if (pushTimer) clearTimeout(pushTimer);
  pushTimer = null;
  pending.clear();
  message.value = '已退出登录，笔记仍保存在本地';
}

async function pull(): Promise<void> {
  if (!token.value) return;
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
  await flushPush();
  await pull();
  await loadStatus();
}

export function useSyncStore() {
  return {
    token,
    account,
    username,
    password,
    verificationCode,
    currentUser,
    status,
    providers,
    syncing,
    message,
    cursor,
    health,
    lastSyncAt,
    loggedIn,
    localMode,
    statusLabel,
    loadStatus,
    loadProviders,
    switchProvider,
    testProvider,
    getSyncConfig,
    saveSyncConfig,
    resetSyncConfig,
    testSyncProvider,
    login,
    register,
    sendVerificationCode,
    enterLocalMode,
    logout,
    pull,
    schedulePush,
    flushPush,
    syncNow,
  };
}

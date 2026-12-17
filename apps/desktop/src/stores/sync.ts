import { computed, ref } from 'vue';
import { ApiClient, ApiError } from '@workbench/api-client';
import type { SyncChange, SyncStatus } from '@workbench/shared-types';
import { useNoteStore } from './notes';

/**
 * 桌面端同步协调（第 3 周）：登录后按游标增量拉取，本地改动批量防抖推送。
 * Token 与游标保存在本地；服务端凭据不进入客户端。
 */
const TOKEN_KEY = 'workbench.token.v1';
const CURSOR_KEY = 'workbench.sync.cursor.v1';
const DEFAULT_BASE_URL = 'http://localhost:8080';

const noteStore = useNoteStore();
const token = ref<string | null>(localStorage.getItem(TOKEN_KEY));
const username = ref<string>(localStorage.getItem('workbench.username.v1') ?? '');
const password = ref('');
const cursor = ref<string>(localStorage.getItem(CURSOR_KEY) ?? '0');
const status = ref<SyncStatus | null>(null);
const syncing = ref(false);
const message = ref('');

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

async function loadStatus(): Promise<void> {
  try {
    status.value = await api.syncStatus();
  } catch (error) {
    message.value = `状态获取失败：${errorText(error)}`;
  }
}

async function login(): Promise<void> {
  if (!username.value.trim() || !password.value) {
    message.value = '请输入用户名与密码';
    return;
  }
  try {
    const result = await api.login({ username: username.value.trim(), password: password.value });
    storeToken(result.token);
    localStorage.setItem('workbench.username.v1', username.value.trim());
    password.value = '';
    message.value = '登录成功';
    await loadStatus();
    await pull();
  } catch (error) {
    message.value = `登录失败：${errorText(error)}`;
  }
}

function logout(): void {
  storeToken(null);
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
    message.value = result.changes.length ? `已拉取 ${result.changes.length} 篇笔记` : '远端已是最新';
  } catch (error) {
    message.value = `拉取失败：${errorText(error)}`;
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
    message.value = `已推送 ${result.applied} 篇笔记`;
  } catch (error) {
    message.value = `推送失败：${errorText(error)}`;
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
    username,
    password,
    status,
    syncing,
    message,
    cursor,
    loggedIn,
    statusLabel,
    loadStatus,
    login,
    logout,
    pull,
    schedulePush,
    flushPush,
    syncNow,
  };
}

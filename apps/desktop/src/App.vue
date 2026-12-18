<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import FolderTree from './components/FolderTree.vue';
import NoteList from './components/NoteList.vue';
import TagBar from './components/TagBar.vue';
import MarkdownEditor from './components/MarkdownEditor.vue';
import AiPanel from './components/AiPanel.vue';
import PublishPanel from './components/PublishPanel.vue';
import { ApiClient } from '@vaultflow/api-sdk';
import type { ShareLink, VersionInfo } from '@vaultflow/shared-types';
import { useNoteStore } from './stores/notes';
import { useSyncStore } from './stores/sync';

const shareApi = new ApiClient({
  baseUrl: 'http://localhost:8080',
  getToken: () => localStorage.getItem('workbench.token.v1'),
});

const {
  folders,
  notes,
  filteredNotes,
  selectedNote,
  selectedNoteId,
  selectedFolderId,
  selectedTag,
  searchQuery,
  saveState,
  lastSavedAt,
  tagCounts,
  folderPaths,
  selectNote,
  createNote,
  updateContent,
  updateTitle,
  setNoteFolder,
  addTag,
  removeTag,
  deleteNote,
  createFolder,
  deleteFolder,
  flush,
} = useNoteStore();

const {
  username,
  password,
  syncing,
  message,
  health,
  lastSyncAt,
  loggedIn,
  statusLabel,
  providers,
  loadStatus,
  loadProviders,
  switchProvider,
  testProvider,
  login,
  logout,
  pull,
  schedulePush,
  syncNow,
} = useSyncStore();

const newTag = ref('');
const syncSettingsOpen = ref(false);
const aiPanelOpen = ref(true);
const publishPanelOpen = ref(false);

// 第 16 周：启动检查服务端版本，离线时静默跳过
const localVersion = __VAULTFLOW_VERSION__;
const updateInfo = ref<VersionInfo | null>(null);
const updateDismissed = ref(false);

// 第 13 周：分享弹窗
const shareOpen = ref(false);
const shares = ref<ShareLink[]>([]);
const shareType = ref<'PUBLIC' | 'PASSWORD'>('PUBLIC');
const sharePassword = ref('');
const shareLink = ref('');

function openShare(): void {
  shareOpen.value = !shareOpen.value;
  shareLink.value = '';
  if (shareOpen.value) void shareApi.listShares().then((list) => { shares.value = list; }).catch(() => { /* 未登录不阻塞 */ });
}

async function createShare(): Promise<void> {
  const note = selectedNote.value;
  if (!note) return;
  try {
    const s = await shareApi.createShare(note.id, shareType.value, shareType.value === 'PASSWORD' ? sharePassword.value : undefined);
    shareLink.value = `http://localhost:8080/s/${s.shareId}`;
    sharePassword.value = '';
    shares.value = await shareApi.listShares();
  } catch (e) {
    message.value = `分享失败：${String(e)}`;
  }
}

async function revokeShare(shareId: string): Promise<void> {
  await shareApi.revokeShare(shareId);
  shares.value = await shareApi.listShares();
}

function copyShareLink(): void {
  if (navigator.clipboard?.writeText && shareLink.value) void navigator.clipboard.writeText(shareLink.value);
}

function handleAiApply(text: string): void {
  const note = selectedNote.value;
  if (!note) return;
  updateContent(note.id, `${note.contentMd}\n\n${text}`);
  schedulePush(note.id);
}

function handleOpenNoteFromAi(id: string): void {
  selectedFolderId.value = null;
  selectedTag.value = null;
  searchQuery.value = '';
  selectNote(id);
}

function openSyncSettings(): void {
  syncSettingsOpen.value = !syncSettingsOpen.value;
  if (syncSettingsOpen.value) void loadProviders();
}

const saveLabel = computed(() => (saveState.value === 'saving' ? '保存中…' : '已保存到本地'));
const savedAtLabel = computed(() => {
  if (!lastSavedAt.value) return '';
  return new Date(lastSavedAt.value).toLocaleTimeString('zh-CN', {
    hour: '2-digit',
    minute: '2-digit',
  });
});

function ensureVisibleSelection(): void {
  if (!filteredNotes.value.some((note) => note.id === selectedNoteId.value)) {
    selectNote(filteredNotes.value[0]?.id ?? null);
  }
}

watch(filteredNotes, ensureVisibleSelection);

function handleCreate(): void {
  const note = createNote();
  schedulePush(note.id);
  ensureVisibleSelection();
}

function handleFolderSelect(id: string | null): void {
  selectedFolderId.value = id;
  selectedTag.value = null;
  ensureVisibleSelection();
}

function handleTagSelect(name: string | null): void {
  selectedTag.value = name;
  ensureVisibleSelection();
}

function handleDelete(): void {
  const note = selectedNote.value;
  if (!note) return;
  if (window.confirm(`删除「${note.title}」？该笔记将从列表移除。`)) {
    deleteNote(note.id);
    schedulePush(note.id, 'DELETE');
  }
}

function handleFolderChange(event: Event): void {
  const note = selectedNote.value;
  if (!note) return;
  setNoteFolder(note.id, (event.target as HTMLSelectElement).value || null);
  schedulePush(note.id);
  ensureVisibleSelection();
}

function handleTitleInput(event: Event): void {
  const note = selectedNote.value;
  if (note) {
    updateTitle(note.id, (event.target as HTMLInputElement).value);
    schedulePush(note.id);
  }
}

function handleContent(value: string): void {
  if (selectedNote.value) {
    updateContent(selectedNote.value.id, value);
    schedulePush(selectedNote.value.id);
  }
}

function handleAddTag(): void {
  const note = selectedNote.value;
  if (!note) return;
  addTag(note.id, newTag.value);
  schedulePush(note.id);
  newTag.value = '';
}

function handleRemoveTag(tag: string): void {
  const note = selectedNote.value;
  if (!note) return;
  removeTag(note.id, tag);
  schedulePush(note.id);
}

function isNewerVersion(remote: string, local: string): boolean {
  const parts = (v: string) => v.replace(/^v/i, '').split('.').map((n) => Number.parseInt(n, 10) || 0);
  const a = parts(remote);
  const b = parts(local);
  for (let i = 0; i < Math.max(a.length, b.length); i++) {
    if ((a[i] ?? 0) > (b[i] ?? 0)) return true;
    if ((a[i] ?? 0) < (b[i] ?? 0)) return false;
  }
  return false;
}

async function checkUpdate(): Promise<void> {
  if (updateDismissed.value) return;
  try {
    const info = await shareApi.version();
    if (info?.version && isNewerVersion(info.version, localVersion)) updateInfo.value = info;
  } catch { /* 离线或后端未启动不阻塞本地使用 */ }
}

function dismissUpdate(): void {
  updateDismissed.value = true;
  updateInfo.value = null;
}

function openRelease(): void {
  const url = updateInfo.value?.releaseUrl;
  if (url && /^https?:\/\//i.test(url)) window.open(url, '_blank', 'noopener');
}

function onBeforeUnload(): void {
  flush();
}

onMounted(() => {
  window.addEventListener('beforeunload', onBeforeUnload);
  void loadStatus();
  void checkUpdate();
  if (loggedIn.value) void pull();
});
onBeforeUnmount(() => window.removeEventListener('beforeunload', onBeforeUnload));
</script>

<template>
  <div class="app-shell">
    <header class="topbar">
      <div class="brand">📝 VaultFlow</div>
      <div class="topbar-right">
        <span class="save-status" :class="{ saving: saveState === 'saving' }">
          <i class="status-dot" />
          {{ saveLabel }}{{ savedAtLabel ? ` · ${savedAtLabel}` : '' }}
        </span>
        <span class="shortcut-hint">Ctrl/Cmd + S 保存</span>
        <div class="sync-area">
          <template v-if="loggedIn">
            <span
              class="sync-status"
              :class="{ offline: health === 'idle', error: health === 'error' }"
              :title="lastSyncAt ? `上次同步 ${new Date(lastSyncAt).toLocaleString('zh-CN')}` : '尚未同步'"
            >{{ statusLabel }}</span>
            <button class="sync-btn" :disabled="syncing" @click="syncNow">同步</button>
            <button class="text-btn" @click="aiPanelOpen = !aiPanelOpen">{{ aiPanelOpen ? '隐藏AI' : 'AI助手' }}</button>
            <button class="text-btn" @click="publishPanelOpen = !publishPanelOpen">{{ publishPanelOpen ? '关闭发布' : '多平台发布' }}</button>
            <button class="text-btn" @click="openSyncSettings">同步源</button>
            <button class="text-btn" @click="logout">退出</button>
          </template>
          <template v-else>
            <input v-model="username" class="auth-input" placeholder="用户名" @keydown.enter="login" />
            <input v-model="password" class="auth-input" type="password" placeholder="密码" @keydown.enter="login" />
            <button class="sync-btn" @click="login">登录同步</button>
          </template>
        </div>
      </div>
    </header>
    <div v-if="message" class="notice" @click="message = ''">{{ message }}</div>
    <div v-if="updateInfo" class="update-banner">
      <span>
        发现新版本 v{{ updateInfo.version }}（当前 v{{ localVersion }}）
        <template v-if="updateInfo.notes"> · {{ updateInfo.notes }}</template>
      </span>
      <button v-if="updateInfo.releaseUrl" class="text-btn" @click="openRelease">查看更新</button>
      <button class="text-btn" @click="dismissUpdate">稍后</button>
    </div>

    <div v-if="syncSettingsOpen" class="sync-settings">
      <div class="settings-head">
        <strong>同步源设置</strong>
        <button class="text-btn" @click="syncSettingsOpen = false">关闭</button>
      </div>
      <p class="settings-hint">凭据由服务端环境变量注入；此处仅切换当前生效的同步源（重启后恢复默认）。</p>
      <table class="provider-table">
        <thead><tr><th>提供者</th><th>状态</th><th>连通</th><th>操作</th></tr></thead>
        <tbody>
          <tr v-for="item in providers" :key="item.type" :class="{ active: item.active }">
            <td>{{ item.type }}<span v-if="item.active" class="active-tag">当前</span></td>
            <td>{{ item.configured ? '已配置' : '未配置' }}</td>
            <td>{{ item.connected ? '✓' : '—' }}</td>
            <td>
              <button class="mini-btn" :disabled="!item.configured || item.active" @click="switchProvider(item.type)">切换</button>
              <button class="mini-btn" :disabled="!item.configured" @click="testProvider(item.type)">测试</button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <div v-if="shareOpen" class="sync-settings">
      <div class="settings-head">
        <strong>分享当前笔记</strong>
        <button class="text-btn" @click="shareOpen = false">关闭</button>
      </div>
      <p class="settings-hint">生成只读链接，可在外网或微信群打开；密码保护需读者输入密码。</p>
      <div class="share-create">
        <select v-model="shareType">
          <option value="PUBLIC">公开只读</option>
          <option value="PASSWORD">密码保护</option>
        </select>
        <input v-if="shareType === 'PASSWORD'" v-model="sharePassword" type="password" placeholder="访问密码" />
        <button class="mini-btn" @click="createShare">生成链接</button>
      </div>
      <div v-if="shareLink" class="share-link" @click="copyShareLink">{{ shareLink }}（点击复制）</div>
      <div v-for="s in shares" :key="s.shareId" class="share-item">
        <span>{{ s.accessType }} · {{ s.noteId.slice(0, 8) }}</span>
        <button class="mini-btn" @click="revokeShare(s.shareId)">撤销</button>
      </div>
    </div>

    <main class="workspace">
      <aside class="sidebar">
        <FolderTree
          :folders="folders"
          :notes="notes"
          :selected-folder-id="selectedFolderId"
          @select="handleFolderSelect"
          @create="createFolder"
          @delete="deleteFolder"
        />
        <TagBar
          :tags="tagCounts"
          :selected-tag="selectedTag"
          @select="handleTagSelect"
        />
      </aside>

      <NoteList
        :notes="filteredNotes"
        :selected-note-id="selectedNoteId"
        :search-query="searchQuery"
        :folder-paths="folderPaths"
        @select="selectNote"
        @create="handleCreate"
        @update:search-query="searchQuery = $event"
      />

      <section class="editor-pane">
        <template v-if="selectedNote">
          <div class="editor-header">
            <input
              class="title-input"
              :value="selectedNote.title"
              placeholder="笔记标题"
              @input="handleTitleInput"
            />
            <div class="editor-actions">
              <select :value="selectedNote.folderId ?? ''" title="移动到目录" @change="handleFolderChange">
                <option value="">未分类</option>
                <option v-for="(path, id) in folderPaths" :key="id" :value="id">{{ path }}</option>
              </select>
              <button class="text-btn" title="分享笔记" @click="openShare">分享</button>
              <button class="danger-btn" title="删除当前笔记" @click="handleDelete">删除</button>
            </div>
          </div>

          <div class="tag-editor">
            <span
              v-for="tag in selectedNote.tags"
              :key="tag"
              class="editable-tag"
              @click="handleRemoveTag(tag)"
            >#{{ tag }} <span class="tag-remove">×</span></span>
            <input
              v-model="newTag"
              class="tag-input"
              placeholder="添加标签（回车确认）"
              @keydown.enter.prevent="handleAddTag"
            />
          </div>

          <MarkdownEditor
            :note="selectedNote"
            @update:content="handleContent"
            @save="flush"
          />
        </template>
        <div v-else class="empty-editor">
          <p>还没有笔记，或者当前筛选条件下没有内容。</p>
          <button class="primary-btn" @click="handleCreate">＋ 新建笔记</button>
        </div>
      </section>

      <AiPanel
        v-if="aiPanelOpen && selectedNote"
        :note-content="selectedNote.contentMd"
        :note-id="selectedNote.id"
        @apply="handleAiApply"
        @open-note="handleOpenNoteFromAi"
      />
      <PublishPanel
        v-if="publishPanelOpen && selectedNote"
        :note-id="selectedNote.id"
        :title="selectedNote.title"
        :content="selectedNote.contentMd"
      />
    </main>
  </div>
</template>

<style scoped>
.app-shell { display: flex; flex-direction: column; height: 100vh; }
.topbar {
  display: flex; align-items: center; justify-content: space-between;
  height: 48px; padding: 0 16px; border-bottom: 1px solid #e5e7eb; flex: 0 0 auto;
}
.brand { font-weight: 700; font-size: 15px; }
.topbar-right { display: flex; align-items: center; gap: 16px; font-size: 12px; color: #6b7280; }
.save-status { display: inline-flex; align-items: center; gap: 6px; }
.status-dot { width: 7px; height: 7px; border-radius: 50%; background: #10b981; }
.save-status.saving .status-dot { background: #f59e0b; }
.sync-area { display: flex; align-items: center; gap: 6px; padding-left: 14px; border-left: 1px solid #e5e7eb; }
.sync-status { color: #059669; }
.sync-status.offline { color: #9ca3af; }
.sync-status.error { color: #dc2626; }
.auth-input {
  width: 92px; height: 26px; border: 1px solid #d1d5db; border-radius: 5px;
  padding: 0 6px; font-size: 12px; outline: none;
}
.sync-btn {
  height: 26px; border: 0; border-radius: 5px; background: #2563eb; color: #fff;
  font-size: 12px; padding: 0 9px; cursor: pointer;
}
.sync-btn:disabled { background: #93c5fd; cursor: default; }
.text-btn { border: 0; background: transparent; color: #6b7280; font-size: 12px; cursor: pointer; }
.notice {
  flex: 0 0 auto; padding: 5px 16px; background: #eff6ff; color: #1d4ed8;
  font-size: 12px; cursor: pointer; border-bottom: 1px solid #dbeafe;
}
.update-banner {
  flex: 0 0 auto; display: flex; gap: 10px; align-items: center;
  padding: 6px 16px; background: #fff7ed; color: #9a3412;
  font-size: 12px; border-bottom: 1px solid #fed7aa;
}
.update-banner span { flex: 1; }
.update-banner .text-btn { color: #9a3412; }
.sync-settings {
  flex: 0 0 auto; padding: 12px 16px; background: #fff; border-bottom: 1px solid #e5e7eb;
  box-shadow: 0 2px 6px rgba(0,0,0,.06);
}
.settings-head { display: flex; justify-content: space-between; align-items: center; font-size: 13px; }
.settings-hint { margin: 6px 0 10px; color: #9ca3af; font-size: 11px; }
.provider-table { width: 100%; border-collapse: collapse; font-size: 12px; }
.provider-table th { text-align: left; color: #6b7280; font-weight: 500; padding: 4px 8px; border-bottom: 1px solid #e5e7eb; }
.provider-table td { padding: 5px 8px; border-bottom: 1px solid #f3f4f6; }
.provider-table tr.active { background: #eff6ff; }
.active-tag { margin-left: 6px; padding: 1px 5px; background: #2563eb; color: #fff; border-radius: 8px; font-size: 10px; }
.mini-btn { margin-right: 6px; padding: 2px 8px; border: 1px solid #d1d5db; background: #fff; border-radius: 4px; font-size: 11px; cursor: pointer; }
.mini-btn:disabled { opacity: .45; cursor: default; }
.share-create { display: flex; gap: 6px; align-items: center; flex-wrap: wrap; }
.share-create select, .share-create input { padding: 4px 6px; border: 1px solid #d1d5db; border-radius: 4px; font-size: 12px; }
.share-link { margin-top: 8px; padding: 6px 8px; background: #eff6ff; color: #1d4ed8; border-radius: 6px; font-size: 12px; cursor: pointer; word-break: break-all; }
.share-item { display: flex; justify-content: space-between; align-items: center; padding: 4px 0; font-size: 11px; color: #6b7280; border-bottom: 1px solid #f3f4f6; }
.workspace { flex: 1; min-height: 0; display: grid; grid-template-columns: 220px 290px minmax(0, 1fr) auto; }
.sidebar { min-width: 0; overflow-y: auto; border-right: 1px solid #e5e7eb; background: #f9fafb; }
.editor-pane { display: flex; flex-direction: column; min-width: 0; min-height: 0; }
.editor-header {
  display: flex; align-items: center; gap: 12px; padding: 10px 16px;
  border-bottom: 1px solid #f3f4f6; flex: 0 0 auto;
}
.title-input {
  flex: 1; min-width: 0; border: 0; outline: none; font-size: 17px; font-weight: 600; color: #111827;
}
.editor-actions { display: flex; align-items: center; gap: 8px; }
.editor-actions select {
  max-width: 180px; height: 28px; border: 1px solid #d1d5db; border-radius: 5px;
  background: #fff; color: #4b5563; font-size: 12px; padding: 0 6px;
}
.danger-btn {
  height: 28px; border: 1px solid #fecaca; border-radius: 5px; background: #fff;
  color: #dc2626; font-size: 12px; cursor: pointer; padding: 0 10px;
}
.danger-btn:hover { background: #fef2f2; }
.tag-editor {
  display: flex; align-items: center; flex-wrap: wrap; gap: 6px;
  padding: 6px 16px; border-bottom: 1px solid #f3f4f6; flex: 0 0 auto;
}
.editable-tag {
  display: inline-flex; align-items: center; gap: 4px; border-radius: 10px;
  background: #dbeafe; color: #1d4ed8; font-size: 11px; padding: 2px 8px; cursor: pointer;
}
.tag-remove { opacity: 0.55; }
.tag-input {
  flex: 1; min-width: 130px; max-width: 220px; height: 24px;
  border: 0; outline: none; font-size: 12px; color: #4b5563;
}
.empty-editor {
  flex: 1; display: flex; flex-direction: column; align-items: center;
  justify-content: center; gap: 12px; color: #9ca3af;
}
.primary-btn {
  border: 0; border-radius: 6px; background: #2563eb; color: #fff;
  padding: 7px 14px; font-size: 13px; cursor: pointer;
}
.primary-btn:hover { background: #1d4ed8; }
</style>

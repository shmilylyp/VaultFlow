<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import FolderTree from './components/FolderTree.vue';
import NoteList from './components/NoteList.vue';
import TagBar from './components/TagBar.vue';
import MarkdownEditor from './components/MarkdownEditor.vue';
import AiPanel from './components/AiPanel.vue';
import PublishPanel from './components/PublishPanel.vue';
import AuthView from './components/AuthView.vue';
import LocalFilePanel from './components/LocalFilePanel.vue';
import SyncConfigPanel from './components/SyncConfigPanel.vue';
import { ApiClient } from '@vaultflow/api-sdk';
import type { ShareLink, VersionInfo } from '@vaultflow/shared-types';
import { useNoteStore } from './stores/notes';
import { useSyncStore } from './stores/sync';
import { useLocalFiles } from './stores/localFiles';

type MenuKey = 'notes' | 'ai' | 'publish' | 'sync' | 'shares';

const menus: { key: MenuKey; icon: string; label: string }[] = [
  { key: 'notes', icon: '📝', label: '笔记' },
  { key: 'ai', icon: '✨', label: 'AI 助手' },
  { key: 'publish', icon: '🚀', label: '多平台发布' },
  { key: 'sync', icon: '🔄', label: '同步与本地' },
  { key: 'shares', icon: '🔗', label: '分享管理' },
];
const activeMenu = ref<MenuKey>('notes');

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
  account,
  currentUser,
  syncing,
  message,
  health,
  lastSyncAt,
  loggedIn,
  localMode,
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

const {
  busy: localFileBusy,
  lastFilePath,
  loadConfig: loadLocalFileConfig,
  saveNote: saveLocalNote,
  reveal: revealLocalDir,
} = useLocalFiles();

const newTag = ref('');
const syncSettingsOpen = ref(true);

// 第 16 周：启动检查服务端版本，离线时静默跳过
const localVersion = __VAULTFLOW_VERSION__;
const updateInfo = ref<VersionInfo | null>(null);
const updateDismissed = ref(false);

// 第 13 周：分享管理
const shares = ref<ShareLink[]>([]);
const shareType = ref<'PUBLIC' | 'PASSWORD'>('PUBLIC');
const sharePassword = ref('');
const shareLink = ref('');

const authVisible = computed(() => !loggedIn.value && !localMode.value);
const activeMenuLabel = computed(() => menus.find((m) => m.key === activeMenu.value)?.label ?? '笔记');
const activeNotes = computed(() => notes.value.filter((note) => !note.isDeleted));

function gotoMenu(key: MenuKey): void {
  activeMenu.value = key;
  if (key === 'shares') void loadShares();
  if (key === 'sync') {
    void loadProviders();
    void loadLocalFileConfig(loggedIn.value);
  }
}

function showNotice(text: string): void {
  message.value = text;
}

async function onSyncConfigChanged(): Promise<void> {
  await loadProviders();
  await loadStatus();
}

async function loadShares(): Promise<void> {
  if (!loggedIn.value) return;
  try {
    shares.value = await shareApi.listShares();
  } catch { /* 未登录不阻塞 */ }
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
  activeMenu.value = 'notes';
}

async function handleSaveLocal(): Promise<void> {
  const note = selectedNote.value;
  if (!note) return;
  try {
    showNotice(await saveLocalNote(note, note.folderId ? folderPaths.value[note.folderId] : undefined, loggedIn.value));
  } catch { /* 详细错误在 localFiles store 状态中 */ }
}

async function handleRevealDir(): Promise<void> {
  try {
    showNotice(await revealLocalDir());
  } catch { /* 详细错误在 localFiles store 状态中 */ }
}

function handleLoginEntry(): void {
  localMode.value = false;
  message.value = '';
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
  <AuthView v-if="authVisible" />

  <div v-else class="app-shell">
    <header class="topbar">
      <div class="brand">
        <span class="brand-mark">◈</span>
        <span>VaultFlow</span>
        <span class="brand-sep">/</span>
        <span class="brand-section">{{ activeMenuLabel }}</span>
      </div>
      <div class="topbar-right">
        <span class="save-status" :class="{ saving: saveState === 'saving' }">
          <i class="status-dot" />
          {{ saveLabel }}{{ savedAtLabel ? ` · ${savedAtLabel}` : '' }}
        </span>
        <div class="sync-area">
          <template v-if="loggedIn">
            <span
              class="sync-status"
              :class="{ offline: health === 'idle', error: health === 'error' }"
              :title="lastSyncAt ? `上次同步 ${new Date(lastSyncAt).toLocaleString('zh-CN')}` : '尚未同步'"
            >{{ statusLabel }}</span>
            <button class="sync-btn" :disabled="syncing" @click="syncNow">立即同步</button>
            <span class="account-chip" :title="currentUser?.email || account">{{ currentUser?.email || account }}</span>
            <button class="text-btn" @click="logout">退出</button>
          </template>
          <template v-else>
            <span class="local-chip">本地模式</span>
            <button class="sync-btn" @click="handleLoginEntry">登录 / 注册</button>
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

    <div class="app-body">
      <nav class="menu-rail">
        <button
          v-for="item in menus"
          :key="item.key"
          class="menu-item"
          :class="{ active: activeMenu === item.key }"
          @click="gotoMenu(item.key)"
        >
          <span class="menu-icon">{{ item.icon }}</span>
          <span>{{ item.label }}</span>
        </button>
        <div class="rail-foot">v{{ localVersion }}</div>
      </nav>

      <main class="menu-content">
        <!-- 笔记页 -->
        <div v-if="activeMenu === 'notes'" class="workspace">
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
                  <button class="text-btn" title="保存为本地 .md 文件" :disabled="localFileBusy" @click="handleSaveLocal">存为本地文件</button>
                  <button v-if="lastFilePath" class="text-btn" title="打开最近保存文件所在目录" :disabled="localFileBusy" @click="handleRevealDir">📂 打开目录</button>
                  <button class="text-btn" @click="gotoMenu('shares')">分享</button>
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
        </div>

        <!-- AI 助手页 -->
        <div v-else-if="activeMenu === 'ai'" class="single-page">
          <div class="page-header">
            <div>
              <h2>AI 助手</h2>
              <p>流式对话、场景改写、知识库问答与 Agent 计费配置。</p>
            </div>
            <label class="note-picker">
              当前笔记
              <select :value="selectedNoteId ?? ''" @change="selectNote(($event.target as HTMLSelectElement).value || null)">
                <option value="">未选择</option>
                <option v-for="note in activeNotes" :key="note.id" :value="note.id">{{ note.title }}</option>
              </select>
            </label>
          </div>
          <div v-if="selectedNote" class="page-grid ai-grid">
            <div class="context-card">
              <div class="context-title">{{ selectedNote.title }}</div>
              <div class="context-meta">更新于 {{ new Date(selectedNote.updatedAt).toLocaleString('zh-CN') }}</div>
              <pre class="context-preview">{{ selectedNote.contentMd.slice(0, 1200) || '（空白笔记）' }}</pre>
              <div class="context-tip">AI 结果可一键追加回当前笔记；知识库问答支持从来源跳转。</div>
            </div>
            <div class="panel-frame ai-frame">
              <AiPanel
                :note-content="selectedNote.contentMd"
                :note-id="selectedNote.id"
                @apply="handleAiApply"
                @open-note="handleOpenNoteFromAi"
              />
            </div>
          </div>
          <div v-else class="page-empty">请先新建或选择一篇笔记，再使用 AI 助手。</div>
        </div>

        <!-- 多平台发布页 -->
        <div v-else-if="activeMenu === 'publish'" class="single-page">
          <div class="page-header">
            <div>
              <h2>多平台发布</h2>
              <p>公众号 / 知乎 / 掘金 / CSDN 内联样式排版与草稿箱。</p>
            </div>
            <label class="note-picker">
              当前笔记
              <select :value="selectedNoteId ?? ''" @change="selectNote(($event.target as HTMLSelectElement).value || null)">
                <option value="">未选择</option>
                <option v-for="note in activeNotes" :key="note.id" :value="note.id">{{ note.title }}</option>
              </select>
            </label>
          </div>
          <div v-if="selectedNote" class="panel-frame publish-frame">
            <PublishPanel
              :note-id="selectedNote.id"
              :title="selectedNote.title"
              :content="selectedNote.contentMd"
            />
          </div>
          <div v-else class="page-empty">请先新建或选择一篇笔记，再进行多平台排版。</div>
        </div>

        <!-- 同步与本地文件页 -->
        <div v-else-if="activeMenu === 'sync'" class="single-page">
          <div class="page-header">
            <div>
              <h2>同步与本地文件</h2>
              <p>管理同步源、立即同步，以及把笔记保存为本地文件和打开所在目录。</p>
            </div>
            <button class="sync-btn" :disabled="syncing || !loggedIn" @click="syncNow">立即同步</button>
          </div>

          <div class="section-card">
            <SyncConfigPanel
              :logged-in="loggedIn"
              @notify="showNotice"
              @changed="onSyncConfigChanged"
            />
          </div>

          <div class="section-card">
            <div class="settings-head">
              <strong>同步源总览</strong>
              <button class="text-btn" @click="syncSettingsOpen = !syncSettingsOpen">{{ syncSettingsOpen ? '收起' : '展开' }}</button>
            </div>
            <p class="settings-hint">状态：{{ statusLabel }}。可在上方配置任意远程同步源，并在此快速切换或测试已配置的源。</p>
            <table v-if="syncSettingsOpen" class="provider-table">
              <thead><tr><th>提供者</th><th>状态</th><th>连通</th><th>操作</th></tr></thead>
              <tbody>
                <tr v-for="item in providers" :key="item.type" :class="{ active: item.active }">
                  <td>{{ item.type }}<span v-if="item.active" class="active-tag">当前</span></td>
                  <td>{{ item.configured ? '已配置' : '未配置' }}</td>
                  <td>{{ item.connected ? '✓' : '—' }}</td>
                  <td>
                    <button class="mini-btn" :disabled="!item.configured || item.active || !loggedIn" @click="switchProvider(item.type)">切换</button>
                    <button class="mini-btn" :disabled="!item.configured || !loggedIn" @click="testProvider(item.type)">测试</button>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>

          <div class="section-card">
            <LocalFilePanel
              :note="selectedNote"
              :notes="notes"
              :folder-paths="folderPaths"
              :logged-in="loggedIn"
              @notify="showNotice"
            />
          </div>
        </div>

        <!-- 分享管理页 -->
        <div v-else class="single-page">
          <div class="page-header">
            <div>
              <h2>分享管理</h2>
              <p>生成只读分享链接、设置访问密码并管理已创建的链接。</p>
            </div>
          </div>
          <div class="section-card">
            <div v-if="!loggedIn" class="page-empty">登录后即可创建与管理分享链接。</div>
            <template v-else>
              <div class="share-create">
                <span>当前笔记：{{ selectedNote?.title || '未选择' }}</span>
                <select v-model="shareType">
                  <option value="PUBLIC">公开只读</option>
                  <option value="PASSWORD">密码保护</option>
                </select>
                <input v-if="shareType === 'PASSWORD'" v-model="sharePassword" type="password" placeholder="访问密码" />
                <button class="mini-btn" :disabled="!selectedNote" @click="createShare">生成链接</button>
              </div>
              <div v-if="shareLink" class="share-link" @click="copyShareLink">{{ shareLink }}（点击复制）</div>
              <table class="provider-table share-table">
                <thead><tr><th>访问方式</th><th>笔记 ID</th><th>过期时间</th><th>操作</th></tr></thead>
                <tbody>
                  <tr v-for="s in shares" :key="s.shareId">
                    <td>{{ s.accessType }}</td>
                    <td>{{ s.noteId.slice(0, 8) }}</td>
                    <td>{{ s.expireAt ? new Date(s.expireAt).toLocaleString('zh-CN') : '永不过期' }}</td>
                    <td><button class="mini-btn" @click="revokeShare(s.shareId)">撤销</button></td>
                  </tr>
                  <tr v-if="shares.length === 0"><td colspan="4" class="empty-cell">暂无分享链接</td></tr>
                </tbody>
              </table>
            </template>
          </div>
        </div>
      </main>
    </div>
  </div>
</template>

<style scoped>
.app-shell { display: flex; flex-direction: column; height: 100vh; }
.topbar {
  display: flex; align-items: center; justify-content: space-between;
  height: 48px; padding: 0 16px; border-bottom: 1px solid #e5e7eb; flex: 0 0 auto;
}
.brand { display: flex; align-items: center; gap: 8px; font-weight: 700; font-size: 14px; color: #111827; }
.brand-mark {
  display: grid; place-items: center; width: 24px; height: 24px; border-radius: 6px;
  background: #2563eb; color: #fff; font-size: 14px;
}
.brand-sep { color: #d1d5db; font-weight: 400; }
.brand-section { color: #6b7280; font-weight: 500; }
.topbar-right { display: flex; align-items: center; gap: 16px; font-size: 12px; color: #6b7280; }
.save-status { display: inline-flex; align-items: center; gap: 6px; }
.status-dot { width: 7px; height: 7px; border-radius: 50%; background: #10b981; }
.save-status.saving .status-dot { background: #f59e0b; }
.sync-area { display: flex; align-items: center; gap: 8px; padding-left: 14px; border-left: 1px solid #e5e7eb; }
.sync-status { color: #059669; }
.sync-status.offline { color: #9ca3af; }
.sync-status.error { color: #dc2626; }
.account-chip, .local-chip {
  max-width: 190px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
  padding: 3px 8px; border-radius: 12px; background: #f3f4f6; color: #4b5563; font-size: 11px;
}
.local-chip { background: #fffbeb; color: #92400e; }
.sync-btn {
  height: 26px; border: 0; border-radius: 5px; background: #2563eb; color: #fff;
  font-size: 12px; padding: 0 10px; cursor: pointer;
}
.sync-btn:disabled { background: #93c5fd; cursor: default; }
.text-btn { border: 0; background: transparent; color: #6b7280; font-size: 12px; cursor: pointer; }
.text-btn:hover { color: #2563eb; }
.text-btn:disabled { opacity: .45; cursor: default; }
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
.app-body { flex: 1; min-height: 0; display: flex; }
.menu-rail {
  width: 132px; flex: 0 0 132px; display: flex; flex-direction: column;
  padding: 12px 8px; border-right: 1px solid #e5e7eb; background: #f9fafb;
}
.menu-item {
  display: flex; align-items: center; gap: 8px; width: 100%; height: 36px;
  padding: 0 10px; margin-bottom: 4px; border: 0; border-radius: 7px;
  background: transparent; color: #4b5563; font-size: 12px; text-align: left; cursor: pointer;
}
.menu-item:hover { background: #eef2f7; }
.menu-item.active { background: #dbeafe; color: #1d4ed8; font-weight: 600; }
.menu-icon { font-size: 14px; }
.rail-foot { margin-top: auto; padding: 0 10px; font-size: 10px; color: #9ca3af; }
.menu-content { flex: 1; min-width: 0; min-height: 0; display: flex; flex-direction: column; }

.workspace { flex: 1; min-height: 0; display: grid; grid-template-columns: 210px 260px minmax(0, 1fr); }
.sidebar { min-width: 0; overflow-y: auto; border-right: 1px solid #e5e7eb; background: #f9fafb; }
.editor-pane { display: flex; flex-direction: column; min-width: 0; min-height: 0; }
.editor-header {
  display: flex; align-items: center; gap: 12px; padding: 10px 16px;
  border-bottom: 1px solid #f3f4f6; flex: 0 0 auto;
}
.title-input {
  flex: 1; min-width: 0; border: 0; outline: none; font-size: 17px; font-weight: 600; color: #111827;
}
.editor-actions { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.editor-actions select {
  max-width: 160px; height: 28px; border: 1px solid #d1d5db; border-radius: 5px;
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

.single-page { flex: 1; min-height: 0; overflow-y: auto; padding: 24px 28px; }
.page-header { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; margin-bottom: 20px; }
.page-header h2 { margin: 0; font-size: 18px; color: #111827; }
.page-header p { margin: 6px 0 0; font-size: 12px; color: #6b7280; }
.note-picker { display: flex; align-items: center; gap: 8px; font-size: 12px; color: #6b7280; }
.note-picker select {
  max-width: 260px; height: 32px; padding: 0 8px; border: 1px solid #d1d5db;
  border-radius: 6px; background: #fff; font-size: 12px; color: #374151;
}
.page-grid { display: flex; flex-wrap: wrap; gap: 20px; align-items: flex-start; }
.context-card {
  flex: 1; min-width: 260px; max-width: 440px; padding: 16px;
  border: 1px solid #e5e7eb; border-radius: 10px; background: #fff;
}
.context-title { font-size: 15px; font-weight: 600; color: #111827; }
.context-meta { margin-top: 4px; font-size: 11px; color: #9ca3af; }
.context-preview {
  margin: 14px 0; padding: 10px; max-height: 360px; overflow: auto;
  border-radius: 6px; background: #f9fafb; font-family: inherit; font-size: 12px;
  line-height: 1.7; color: #4b5563; white-space: pre-wrap; word-break: break-word;
}
.context-tip { font-size: 11px; color: #6b7280; }
.panel-frame { border-radius: 10px; overflow: hidden; border: 1px solid #e5e7eb; }
.ai-frame { width: 400px; }
.publish-frame { width: 560px; max-width: 100%; }
.ai-frame :deep(.ai-panel), .publish-frame :deep(.publish-panel) {
  width: 100%; min-width: 0; border-left: 0; border: 0; max-height: calc(100vh - 210px); overflow-y: auto;
}
.section-card {
  margin-bottom: 18px; padding: 6px 0; background: #fff;
  border: 1px solid #e5e7eb; border-radius: 10px;
}
.settings-head { display: flex; justify-content: space-between; align-items: center; padding: 12px 18px 0; font-size: 13px; }
.settings-hint { margin: 6px 18px 10px; color: #9ca3af; font-size: 11px; }
.provider-table { width: 100%; border-collapse: collapse; font-size: 12px; }
.provider-table th { text-align: left; color: #6b7280; font-weight: 500; padding: 8px 18px; border-bottom: 1px solid #e5e7eb; }
.provider-table td { padding: 8px 18px; border-bottom: 1px solid #f3f4f6; color: #374151; }
.provider-table tr.active { background: #eff6ff; }
.active-tag { margin-left: 6px; padding: 1px 5px; background: #2563eb; color: #fff; border-radius: 8px; font-size: 10px; }
.mini-btn { margin-right: 6px; padding: 3px 10px; border: 1px solid #d1d5db; background: #fff; border-radius: 4px; font-size: 11px; cursor: pointer; }
.mini-btn:disabled { opacity: .45; cursor: default; }
.share-create { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; padding: 12px 18px; font-size: 12px; color: #4b5563; }
.share-create select, .share-create input { padding: 5px 8px; border: 1px solid #d1d5db; border-radius: 4px; font-size: 12px; }
.share-link { margin: 0 18px 12px; padding: 8px 10px; background: #eff6ff; color: #1d4ed8; border-radius: 6px; font-size: 12px; cursor: pointer; word-break: break-all; }
.empty-cell { text-align: center; color: #9ca3af; padding: 22px !important; }
.page-empty { padding: 40px; text-align: center; color: #9ca3af; font-size: 13px; }
</style>

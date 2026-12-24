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
import { getApiBaseUrl } from './apiBase';

type MenuKey = 'notes' | 'ai' | 'publish' | 'sync' | 'shares';

const menus: { key: MenuKey; icon: string; label: string; en: string }[] = [
  { key: 'notes', icon: 'M4 5.5A1.5 1.5 0 0 1 5.5 4h9A1.5 1.5 0 0 1 16 5.5v13a.5.5 0 0 1-.5.5h-10a.5.5 0 0 1-.5-.5zM7 8h6M7 11h6M7 14h4', label: '笔记工作台', en: 'DESK' },
  { key: 'ai', icon: 'M10 2.5l1.6 4.9L16.5 9l-4.9 1.6L10 15.5l-1.6-4.9L3.5 9l4.9-1.6zM15.5 14l.6 1.9 1.9.6-1.9.6-.6 1.9-.6-1.9-1.9-.6 1.9-.6z', label: 'AI 助手', en: 'INTELLIGENCE' },
  { key: 'publish', icon: 'M4 12.5l8-8 3.5 3.5-8 8L4 17l1-4.5zM11 5.5l3.5 3.5M4 17h12', label: '多平台发布', en: 'PUBLISH' },
  { key: 'sync', icon: 'M16.5 7A6.5 6.5 0 0 0 5.2 5.3L3.5 7M3.5 13A6.5 6.5 0 0 0 14.8 14.7l1.7-1.7M3.5 3.5V7H7M16.5 16.5V13H13', label: '同步与本地', en: 'SYNC' },
  { key: 'shares', icon: 'M8.5 11.5a3.5 3.5 0 0 0 5 0l2-2a3.5 3.5 0 0 0-5-5l-1 1M11.5 8.5a3.5 3.5 0 0 0-5 0l-2 2a3.5 3.5 0 0 0 5 5l1-1', label: '分享管理', en: 'SHARE' },
];
const activeMenu = ref<MenuKey>('notes');

const shareApi = new ApiClient({
  baseUrl: getApiBaseUrl(),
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

// 三栏折叠状态（菜单导轨 / 目录标签 / 笔记列表），持久化到 localStorage
const LAYOUT_KEY = 'vaultflow.layout.v1';
type LayoutState = {
  railCollapsed: boolean;
  sidebarCollapsed: boolean;
  notesCollapsed: boolean;
  directoryCollapsed: boolean;
  tagsCollapsed: boolean;
};
const defaultLayout: LayoutState = {
  railCollapsed: false,
  sidebarCollapsed: false,
  notesCollapsed: false,
  directoryCollapsed: false,
  tagsCollapsed: false,
};
function loadLayout(): LayoutState {
  try {
    const raw = localStorage.getItem(LAYOUT_KEY);
    if (raw) return { ...defaultLayout, ...(JSON.parse(raw) as Partial<LayoutState>) };
  } catch { /* 损坏时回退默认布局 */ }
  return { ...defaultLayout };
}
const layout = ref<LayoutState>(loadLayout());
watch(layout, (value) => {
  try { localStorage.setItem(LAYOUT_KEY, JSON.stringify(value)); } catch { /* 忽略存储受限 */ }
}, { deep: true });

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
    shareLink.value = `${getApiBaseUrl()}/s/${s.shareId}`;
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

// 编辑器全屏：隐藏工作台其他区域，并尝试进入浏览器/窗口全屏；Esc 退出
const editorFullscreen = ref(false);
async function toggleEditorFullscreen(): Promise<void> {
  if (editorFullscreen.value) {
    editorFullscreen.value = false;
    if (document.fullscreenElement) {
      try { await document.exitFullscreen(); } catch { /* 忽略退出失败 */ }
    }
    window.dispatchEvent(new Event('resize'));
    return;
  }
  editorFullscreen.value = true;
  try { await document.documentElement.requestFullscreen(); } catch { /* 仅应用内全屏 */ }
  window.dispatchEvent(new Event('resize'));
}
function onFullscreenChange(): void {
  if (!document.fullscreenElement && editorFullscreen.value) {
    editorFullscreen.value = false;
    window.dispatchEvent(new Event('resize'));
  }
}
function onGlobalKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' && editorFullscreen.value) void toggleEditorFullscreen();
}

onMounted(() => {
  window.addEventListener('beforeunload', onBeforeUnload);
  document.addEventListener('fullscreenchange', onFullscreenChange);
  window.addEventListener('keydown', onGlobalKeydown);
  void loadStatus();
  void checkUpdate();
  if (loggedIn.value) void pull();
});
onBeforeUnmount(() => {
  window.removeEventListener('beforeunload', onBeforeUnload);
  document.removeEventListener('fullscreenchange', onFullscreenChange);
  window.removeEventListener('keydown', onGlobalKeydown);
});
</script>

<template>
  <AuthView v-if="authVisible" />

  <div v-else class="app-shell" :class="{ 'editor-fullscreen': editorFullscreen }">
    <header class="topbar">
      <div class="brand">
        <span class="brand-seal">◈</span>
        <span class="brand-word">VaultFlow</span>
        <span class="brand-cn">墨流</span>
        <span class="brand-sep">/</span>
        <span class="brand-section">{{ activeMenuLabel }}</span>
      </div>
      <div class="layout-toggles" aria-label="面板显隐">
        <button
          class="layout-btn"
          :class="{ off: layout.railCollapsed }"
          :title="layout.railCollapsed ? '展开导航' : '折叠导航'"
          @click="layout.railCollapsed = !layout.railCollapsed"
        >
          <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.4" stroke-linejoin="round" aria-hidden="true">
            <rect x="2.5" y="3.5" width="15" height="13" rx="2" />
            <path d="M7 3.5v13" />
          </svg>
        </button>
        <template v-if="activeMenu === 'notes'">
          <button
            class="layout-btn"
            :class="{ off: layout.sidebarCollapsed }"
            :title="layout.sidebarCollapsed ? '展开目录与标签' : '折叠目录与标签'"
            @click="layout.sidebarCollapsed = !layout.sidebarCollapsed"
          >
            <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.4" stroke-linejoin="round" aria-hidden="true">
              <rect x="2.5" y="3.5" width="15" height="13" rx="2" />
              <path d="M9 3.5v13" />
            </svg>
          </button>
          <button
            class="layout-btn"
            :class="{ off: layout.notesCollapsed }"
            :title="layout.notesCollapsed ? '展开笔记列表' : '折叠笔记列表'"
            @click="layout.notesCollapsed = !layout.notesCollapsed"
          >
            <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.4" stroke-linejoin="round" aria-hidden="true">
              <rect x="2.5" y="3.5" width="15" height="13" rx="2" />
              <path d="M12.5 3.5v13" />
            </svg>
          </button>
        </template>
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
      <nav class="menu-rail" :class="{ collapsed: layout.railCollapsed }">
        <div class="rail-head">
          <span class="rail-caption">WORKSPACE</span>
          <button
            class="rail-fold"
            :title="layout.railCollapsed ? '展开导航' : '折叠导航'"
            @click="layout.railCollapsed = !layout.railCollapsed"
          >
            <svg class="fold-chevron" :class="{ folded: layout.railCollapsed }" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
              <path d="M12.5 5l-5 5 5 5" />
            </svg>
          </button>
        </div>
        <button
          v-for="item in menus"
          :key="item.key"
          class="menu-item"
          :class="{ active: activeMenu === item.key }"
          :title="layout.railCollapsed ? item.label : undefined"
          @click="gotoMenu(item.key)"
        >
          <svg class="menu-icon" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path :d="item.icon" />
          </svg>
          <span class="menu-text">
            <span class="menu-label">{{ item.label }}</span>
            <span class="menu-en">{{ item.en }}</span>
          </span>
        </button>
        <div class="rail-foot">VAULTFLOW <span>v{{ localVersion }}</span></div>
      </nav>

      <main class="menu-content">
        <!-- 笔记页 -->
        <div v-if="activeMenu === 'notes'" class="workspace">
          <aside v-if="!layout.sidebarCollapsed" class="sidebar">
            <FolderTree
              :folders="folders"
              :notes="notes"
              :selected-folder-id="selectedFolderId"
              :collapsed="layout.directoryCollapsed"
              @update:collapsed="layout.directoryCollapsed = $event"
              @fold="layout.sidebarCollapsed = true"
              @select="handleFolderSelect"
              @create="createFolder"
              @delete="deleteFolder"
            />
            <TagBar
              :tags="tagCounts"
              :selected-tag="selectedTag"
              :collapsed="layout.tagsCollapsed"
              @update:collapsed="layout.tagsCollapsed = $event"
              @select="handleTagSelect"
            />
          </aside>
          <button
            v-else
            class="collapsed-strip"
            title="展开目录与标签"
            @click="layout.sidebarCollapsed = false"
          >
            <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
              <path d="M7.5 5l5 5-5 5" />
            </svg>
            <span>目录 · 标签</span>
          </button>

          <NoteList
            v-if="!layout.notesCollapsed"
            :notes="filteredNotes"
            :selected-note-id="selectedNoteId"
            :search-query="searchQuery"
            :folder-paths="folderPaths"
            @select="selectNote"
            @create="handleCreate"
            @fold="layout.notesCollapsed = true"
            @update:search-query="searchQuery = $event"
          />
          <button
            v-else
            class="collapsed-strip"
            title="展开笔记列表"
            @click="layout.notesCollapsed = false"
          >
            <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
              <path d="M7.5 5l5 5-5 5" />
            </svg>
            <span>笔记列表</span>
          </button>

          <section class="editor-pane">
            <template v-if="selectedNote">
              <div class="editor-header">
                <div class="title-block">
                  <span class="eyebrow">MANUSCRIPT · 手稿</span>
                  <input
                    class="title-input"
                    :value="selectedNote.title"
                    placeholder="笔记标题"
                    @input="handleTitleInput"
                  />
                </div>
                <div class="editor-actions">
                  <select :value="selectedNote.folderId ?? ''" title="移动到目录" @change="handleFolderChange">
                    <option value="">未分类</option>
                    <option v-for="(path, id) in folderPaths" :key="id" :value="id">{{ path }}</option>
                  </select>
                  <button class="text-btn" title="保存为本地 .md 文件" :disabled="localFileBusy" @click="handleSaveLocal">存为本地文件</button>
                  <button v-if="lastFilePath" class="text-btn" title="打开最近保存文件所在目录" :disabled="localFileBusy" @click="handleRevealDir">打开目录</button>
                  <button
                    class="fullscreen-btn"
                    :class="{ active: editorFullscreen }"
                    :title="editorFullscreen ? '退出全屏（Esc）' : '全屏编辑（Esc 退出）'"
                    @click="toggleEditorFullscreen"
                  >
                    <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                      <path v-if="editorFullscreen" d="M7.5 3v3A1.5 1.5 0 0 1 6 7.5H3M12.5 3v3a1.5 1.5 0 0 0 1.5 1.5h3M17 12.5h-3a1.5 1.5 0 0 0-1.5 1.5v3M3 12.5h3A1.5 1.5 0 0 1 7.5 14v3" />
                      <path v-else d="M3 7.5V4.5A1.5 1.5 0 0 1 4.5 3h3M12.5 3h3A1.5 1.5 0 0 1 17 4.5v3M17 12.5v3a1.5 1.5 0 0 1-1.5 1.5h-3M7.5 17h-3A1.5 1.5 0 0 1 3 15.5v-3" />
                    </svg>
                    <span>{{ editorFullscreen ? '退出全屏' : '全屏' }}</span>
                  </button>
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
              <span class="eyebrow">02 / INTELLIGENCE</span>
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
              <span class="eyebrow">03 / PUBLISH</span>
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
          <div v-if="selectedNote" class="page-grid publish-grid">
            <div class="context-card">
              <div class="context-title">{{ selectedNote.title }}</div>
              <div class="context-meta">更新于 {{ new Date(selectedNote.updatedAt).toLocaleString('zh-CN') }}</div>
              <pre class="context-preview">{{ selectedNote.contentMd.slice(0, 1200) || '（空白笔记）' }}</pre>
              <div class="context-tip">选择平台后复制内联样式 HTML，或直接推送到服务端草稿箱；草稿箱记录显示在排版面板下方。</div>
            </div>
            <div class="panel-frame publish-frame">
              <PublishPanel
                :note-id="selectedNote.id"
                :title="selectedNote.title"
                :content="selectedNote.contentMd"
              />
            </div>
          </div>
          <div v-else class="page-empty">请先新建或选择一篇笔记，再进行多平台排版。</div>
        </div>

        <!-- 同步与本地文件页 -->
        <div v-else-if="activeMenu === 'sync'" class="single-page">
          <div class="page-header">
            <div>
              <span class="eyebrow">04 / SYNC &amp; LOCAL</span>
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
              <span class="eyebrow">05 / SHARE</span>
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
.app-shell { display: flex; flex-direction: column; height: 100vh; background: linear-gradient(180deg, var(--sky-0) 0%, var(--sky-1) 26%, var(--sky-2) 100%); }
.topbar {
  display: flex; align-items: center; justify-content: space-between;
  height: 54px; padding: 0 22px; border-bottom: 1px solid var(--line);
  background: rgba(255, 255, 255, .82); backdrop-filter: blur(14px);
  flex: 0 0 auto;
}
.brand { display: flex; align-items: center; gap: 10px; }
.brand-seal {
  display: grid; place-items: center; width: 28px; height: 28px;
  border-radius: 9px; background: linear-gradient(135deg, #5bb8d4 0%, #2b90a3 100%);
  color: #fff; font-size: 15px; line-height: 1;
  box-shadow: 0 3px 9px rgba(43, 144, 163, .25);
}
.brand-word {
  font-family: var(--font-display); font-size: 16px; font-weight: 600;
  letter-spacing: .09em; color: var(--ink);
}
.brand-cn {
  font-size: 11px; color: var(--leaf); letter-spacing: .12em;
  padding-left: 10px; border-left: 1px solid var(--line);
}
.brand-sep { color: var(--line-strong); font-weight: 400; }
.brand-section { font-size: 12px; color: var(--ink-3); letter-spacing: .04em; }
.layout-toggles {
  display: flex; align-items: center; gap: 4px; margin-left: 22px;
  padding: 3px; border: 1px solid var(--line); border-radius: 10px; background: var(--sheet-soft);
}
.layout-btn {
  display: grid; place-items: center; width: 28px; height: 24px; padding: 0;
  border: 0; border-radius: 7px; background: transparent; color: var(--sea-deep);
  cursor: pointer; transition: background .16s ease, color .16s ease, opacity .16s ease;
}
.layout-btn svg { width: 15px; height: 15px; }
.layout-btn:hover { background: var(--sea-soft); }
.layout-btn.off { color: var(--ink-4); opacity: .65; }
.topbar-right { display: flex; align-items: center; gap: 16px; font-size: 11px; color: var(--ink-3); margin-left: auto; }
.save-status { display: inline-flex; align-items: center; gap: 7px; font-family: var(--font-mono); }
.status-dot {
  width: 6px; height: 6px; border-radius: 50%; background: var(--leaf);
  animation: vf-breathe 3.2s ease-in-out infinite;
}
.save-status.saving .status-dot { background: var(--sun); animation-duration: .8s; }
.sync-area { display: flex; align-items: center; gap: 9px; padding-left: 16px; border-left: 1px solid var(--line); }
.sync-status { color: var(--leaf-deep); font-weight: 500; }
.sync-status.offline { color: var(--ink-4); }
.sync-status.error { color: #c96a5b; }
.account-chip, .local-chip {
  max-width: 190px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
  padding: 3px 10px; border-radius: 20px; background: var(--sky-1);
  border: 1px solid var(--line); color: var(--ink-2); font-size: 11px;
}
.local-chip { background: var(--leaf-soft); border-color: #cce8d6; color: var(--leaf-deep); }
.sync-btn {
  height: 28px; border: 0; border-radius: 8px;
  background: linear-gradient(135deg, #3aa6b8 0%, #2b90a3 100%);
  color: #fff; font-size: 11px; padding: 0 12px;
  box-shadow: 0 2px 8px rgba(43, 144, 163, .2);
  transition: transform .16s ease, box-shadow .16s ease;
}
.sync-btn:hover:not(:disabled) { transform: translateY(-1px); box-shadow: 0 4px 12px rgba(43, 144, 163, .28); }
.sync-btn:disabled { background: var(--line); box-shadow: none; color: var(--ink-3); }
.text-btn {
  border: 0; background: transparent; color: var(--ink-3); font-size: 11px;
  padding: 3px 4px; transition: color .16s ease;
}
.text-btn:hover { color: var(--sea-deep); }
.text-btn:disabled { opacity: .45; }
.notice {
  flex: 0 0 auto; padding: 7px 22px; background: var(--sky-soft); color: #2c6f93;
  font-size: 12px; cursor: pointer; border-bottom: 1px solid #d2e8f6;
  animation: vf-fade .2s ease;
}
.update-banner {
  flex: 0 0 auto; display: flex; gap: 10px; align-items: center;
  padding: 7px 22px; background: var(--leaf-soft); color: var(--leaf-deep);
  font-size: 12px; border-bottom: 1px solid #cde6d6;
  animation: vf-fade .2s ease;
}
.update-banner span { flex: 1; }
.update-banner .text-btn { color: var(--leaf-deep); }
.app-body { flex: 1; min-height: 0; display: flex; }
.menu-rail {
  width: 178px; flex: 0 0 178px; display: flex; flex-direction: column;
  padding: 18px 11px 14px; border-right: 1px solid var(--line);
  background: linear-gradient(180deg, rgba(255, 255, 255, .78) 0%, rgba(233, 246, 246, .65) 100%);
  backdrop-filter: blur(10px);
  transition: width .22s ease, flex-basis .22s ease, padding .22s ease;
}
.menu-rail.collapsed { width: 56px; flex-basis: 56px; padding: 14px 8px; }
.rail-head { display: flex; align-items: center; justify-content: space-between; min-height: 26px; }
.rail-caption {
  font-family: var(--font-mono); font-size: 9px; letter-spacing: .2em;
  color: var(--ink-4); padding: 0 10px 8px;
}
.rail-fold {
  display: grid; place-items: center; flex: 0 0 24px; width: 24px; height: 24px; padding: 0;
  border: 0; border-radius: 7px; background: transparent; color: var(--ink-3); cursor: pointer;
  transition: background .16s ease, color .16s ease;
}
.rail-fold:hover { background: var(--sea-soft); color: var(--sea-deep); }
.fold-chevron { width: 15px; height: 15px; transition: transform .22s ease; }
.fold-chevron.folded { transform: rotate(180deg); }
.menu-rail.collapsed .rail-caption { display: none; }
.menu-rail.collapsed .rail-fold { margin: 0 auto 8px; }
.menu-item {
  position: relative; display: flex; align-items: center; gap: 11px; width: 100%;
  min-height: 46px; padding: 7px 11px; margin-bottom: 4px; border: 0; border-radius: 11px;
  background: transparent; color: var(--ink-2); text-align: left;
  transition: background .18s ease, color .18s ease, transform .16s ease, box-shadow .18s ease;
}
.menu-item:hover { background: rgba(255, 255, 255, .85); color: var(--sea-deep); }
.menu-item.active {
  background: linear-gradient(135deg, #3aa4b7 0%, #2c8ea2 100%);
  color: #fff; box-shadow: 0 4px 14px rgba(43, 144, 163, .24);
  transform: translateX(1px);
}
.menu-rail.collapsed .menu-item { justify-content: center; padding: 0; min-height: 42px; }
.menu-rail.collapsed .menu-item.active { transform: none; }
.menu-icon { flex: 0 0 18px; width: 18px; height: 18px; opacity: .78; }
.menu-item:hover .menu-icon { opacity: 1; color: var(--sea); }
.menu-item.active .menu-icon { opacity: 1; color: #fff; }
.menu-text { display: flex; flex-direction: column; gap: 1px; min-width: 0; }
.menu-label { font-size: 12.5px; font-weight: 500; letter-spacing: .03em; }
.menu-en {
  font-family: var(--font-mono); font-size: 8.5px; letter-spacing: .14em;
  color: var(--ink-4); text-transform: uppercase;
}
.menu-item.active .menu-en { color: rgba(255, 255, 255, .75); }
.menu-rail.collapsed .menu-text { display: none; }
.rail-foot {
  margin-top: auto; padding: 12px 10px 0; border-top: 1px solid var(--line);
  font-family: var(--font-mono); font-size: 9px; letter-spacing: .14em; color: var(--ink-4);
}
.rail-foot span { display: block; margin-top: 3px; letter-spacing: .04em; }
.menu-rail.collapsed .rail-foot { display: none; }
.menu-content { flex: 1; min-width: 0; min-height: 0; display: flex; flex-direction: column; }

.workspace { flex: 1; min-height: 0; display: flex; }
.sidebar {
  width: 220px; flex: 0 0 220px; min-width: 0; overflow-y: auto;
  border-right: 1px solid var(--line);
  background: linear-gradient(180deg, rgba(244, 251, 253, .9), rgba(238, 248, 241, .75));
}
.collapsed-strip {
  width: 36px; flex: 0 0 36px; display: flex; flex-direction: column; align-items: center; gap: 12px;
  padding: 16px 0; border: 0; border-right: 1px solid var(--line);
  background: linear-gradient(180deg, rgba(244, 251, 253, .9), rgba(238, 248, 241, .75));
  color: var(--ink-3); cursor: pointer; transition: background .16s ease, color .16s ease;
}
.collapsed-strip:hover { background: var(--sea-soft); color: var(--sea-deep); }
.collapsed-strip svg { width: 16px; height: 16px; flex: 0 0 16px; }
.collapsed-strip span { writing-mode: vertical-rl; letter-spacing: .24em; font-size: 11px; }
.editor-pane { flex: 1; display: flex; flex-direction: column; min-width: 0; min-height: 0; background: var(--sheet); animation: vf-fade .25s ease; }
.app-shell.editor-fullscreen .topbar,
.app-shell.editor-fullscreen .notice,
.app-shell.editor-fullscreen .update-banner,
.app-shell.editor-fullscreen .menu-rail { display: none; }
.app-shell.editor-fullscreen .workspace > :not(.editor-pane) { display: none; }
.app-shell.editor-fullscreen .editor-header { padding: 18px 36px 14px; }
.app-shell.editor-fullscreen .tag-editor { padding: 10px 36px; }
.app-shell.editor-fullscreen .title-input { font-size: 24px; }
.app-shell.editor-fullscreen .vditor-toolbar { padding: 10px 36px; }
.editor-header {
  display: flex; align-items: flex-end; justify-content: space-between; gap: 16px;
  padding: 15px 24px 12px; border-bottom: 1px solid var(--line-soft); flex: 0 0 auto;
}
.title-block { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 2px; }
.title-input {
  width: 100%; min-width: 0; border: 0; border-bottom: 1px solid transparent; border-radius: 0;
  background: transparent; outline: none; font-family: var(--font-display);
  font-size: 21px; font-weight: 600; letter-spacing: .02em; color: var(--ink); padding: 0 0 2px;
}
.title-input:focus { border-bottom-color: var(--sea); box-shadow: none; }
.title-input::placeholder { color: var(--ink-4); font-weight: 400; }
.editor-actions { display: flex; align-items: center; gap: 4px; flex-wrap: wrap; padding-bottom: 2px; }
.fullscreen-btn {
  display: inline-flex; align-items: center; gap: 4px; height: 28px; padding: 0 9px;
  border: 1px solid var(--line); border-radius: 8px; background: var(--sheet);
  color: var(--ink-3); font-size: 11px; cursor: pointer;
  transition: background .16s ease, border-color .16s ease, color .16s ease;
}
.fullscreen-btn svg { width: 13px; height: 13px; flex: 0 0 13px; }
.fullscreen-btn:hover { background: var(--sea-soft); border-color: #c6e3ec; color: var(--sea-deep); }
.fullscreen-btn.active {
  border-color: transparent; color: #fff;
  background: linear-gradient(135deg, #3aa4b7 0%, #2c8ea2 100%);
}
.editor-actions select {
  max-width: 150px; height: 28px; border: 1px solid var(--line); border-radius: 8px;
  background: var(--sheet-soft); color: var(--ink-2); font-size: 11px; padding: 0 7px;
}
.danger-btn {
  height: 28px; border: 1px solid #f0d5d2; border-radius: 8px; background: var(--sheet);
  color: #c96a5b; font-size: 11px; cursor: pointer; padding: 0 10px;
  transition: background .16s ease, border-color .16s ease;
}
.danger-btn:hover { background: #fff5f3; border-color: #e4a9a1; }
.tag-editor {
  display: flex; align-items: center; flex-wrap: wrap; gap: 6px;
  padding: 8px 24px; border-bottom: 1px solid var(--line-soft); flex: 0 0 auto;
}
.editable-tag {
  display: inline-flex; align-items: center; gap: 5px; border-radius: 20px;
  background: var(--sea-soft); border: 1px solid #cfe8ee;
  color: var(--sea-deep); font-size: 11px; padding: 2px 9px; cursor: pointer;
  transition: background .16s ease;
}
.editable-tag:hover { background: #d2ecf1; }
.tag-remove { opacity: .6; font-family: var(--font-mono); }
.tag-input {
  flex: 1; min-width: 130px; max-width: 220px; height: 24px;
  border: 0; border-bottom: 1px dashed var(--line-strong); border-radius: 0;
  background: transparent; outline: none; font-size: 11px; color: var(--ink-2); padding: 0 4px;
}
.tag-input:focus { border-bottom-color: var(--sea); box-shadow: none; }
.empty-editor {
  flex: 1; display: flex; flex-direction: column; align-items: center;
  justify-content: center; gap: 14px; color: var(--ink-3);
}
.empty-editor::before {
  content: '◈'; font-size: 34px; color: #b6dbe4; margin-bottom: 4px;
}
.empty-editor p { margin: 0; font-family: var(--font-display); font-size: 16px; }
.primary-btn {
  border: 0; border-radius: 9px; background: linear-gradient(135deg, #3aa6b8, #2b90a3);
  color: #fff; padding: 8px 18px; font-size: 12px; cursor: pointer;
  box-shadow: 0 3px 10px rgba(43, 144, 163, .22);
  transition: transform .16s ease, box-shadow .16s ease;
}
.primary-btn:hover { transform: translateY(-1px); box-shadow: 0 5px 14px rgba(43, 144, 163, .28); }

.single-page { flex: 1; min-height: 0; overflow-y: auto; padding: 30px 38px 42px; animation: vf-rise .28s ease; }
.page-header {
  display: flex; justify-content: space-between; align-items: flex-end; gap: 16px;
  padding-bottom: 18px; margin-bottom: 24px; border-bottom: 1px solid var(--line);
}
.page-header h2 { margin: 4px 0 0; font-family: var(--font-display); font-size: 24px; font-weight: 600; letter-spacing: .03em; color: var(--ink); }
.page-header p { margin: 6px 0 0; font-size: 12px; color: var(--ink-3); }
.note-picker { display: flex; align-items: center; gap: 9px; font-size: 11px; color: var(--ink-3); }
.note-picker select {
  max-width: 260px; height: 32px; padding: 0 10px; border: 1px solid var(--line);
  border-radius: 9px; background: var(--sheet); font-size: 12px; color: var(--ink-2);
}
.page-grid {
  display: grid; grid-template-columns: minmax(260px, .85fr) minmax(420px, 1.15fr);
  gap: 22px; align-items: stretch; max-width: 1280px;
}
.context-card {
  min-width: 0; display: flex; flex-direction: column; padding: 20px;
  border: 1px solid var(--line); border-top: 3px solid var(--sky);
  border-radius: var(--radius-lg); background: var(--sheet); box-shadow: var(--shadow-1);
}
.context-title { font-family: var(--font-display); font-size: 18px; font-weight: 600; color: var(--ink); }
.context-meta { margin-top: 4px; font-family: var(--font-mono); font-size: 10px; color: var(--ink-3); }
.context-preview {
  flex: 1; margin: 14px 0; padding: 12px 14px; max-height: calc(100vh - 290px); overflow: auto;
  border: 1px solid var(--line-soft); border-radius: 10px;
  background: var(--sheet-soft); font-family: var(--font-mono); font-size: 11px;
  line-height: 1.8; color: var(--ink-2); white-space: pre-wrap; word-break: break-word;
}
.context-tip { font-size: 11px; color: var(--ink-3); padding-left: 10px; border-left: 2px solid var(--leaf); }
.panel-frame { min-width: 0; border-radius: var(--radius-lg); overflow: hidden; border: 1px solid var(--line); box-shadow: var(--shadow-1); }
.ai-frame :deep(.ai-panel), .publish-frame :deep(.publish-panel) {
  width: 100%; min-width: 0; height: 100%; border-left: 0; border: 0;
  max-height: calc(100vh - 210px); overflow-y: auto;
}
@media (max-width: 900px) {
  .page-grid { grid-template-columns: 1fr; }
  .context-preview { max-height: 220px; }
}
.section-card {
  margin-bottom: 20px; padding: 6px 0; background: rgba(255, 255, 255, .92);
  border: 1px solid var(--line); border-radius: var(--radius-lg); box-shadow: var(--shadow-1);
}
.settings-head { display: flex; justify-content: space-between; align-items: center; padding: 14px 22px 0; font-size: 13px; }
.settings-hint { margin: 6px 22px 12px; color: var(--ink-3); font-size: 11px; }
.provider-table { width: 100%; border-collapse: collapse; font-size: 12px; }
.provider-table th {
  text-align: left; color: var(--ink-3); font-family: var(--font-mono); font-size: 10px;
  font-weight: 600; letter-spacing: .12em; text-transform: uppercase;
  padding: 10px 22px; border-bottom: 1px solid var(--line); background: var(--sheet-soft);
}
.provider-table td { padding: 10px 22px; border-bottom: 1px solid var(--line-soft); color: var(--ink-2); }
.provider-table tbody tr:hover { background: var(--sheet-soft); }
.provider-table tr.active { background: var(--sea-soft); }
.provider-table tr.active td:first-child { box-shadow: inset 3px 0 0 var(--sea); color: var(--sea-deep); font-weight: 600; }
.active-tag { margin-left: 7px; padding: 1px 7px; background: var(--sea); color: #fff; border-radius: 10px; font-size: 9px; letter-spacing: .06em; }
.mini-btn {
  margin-right: 6px; padding: 4px 11px; border: 1px solid var(--line-strong);
  background: var(--sheet); border-radius: 8px; font-size: 11px; color: var(--ink-2);
  transition: border-color .16s ease, color .16s ease, background .16s ease;
}
.mini-btn:hover:not(:disabled) { border-color: var(--sea); color: var(--sea-deep); background: var(--sea-soft); }
.mini-btn:disabled { opacity: .4; }
.share-create { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; padding: 16px 22px; font-size: 12px; color: var(--ink-2); }
.share-create select, .share-create input { padding: 5px 9px; border: 1px solid var(--line); border-radius: 8px; font-size: 12px; }
.share-link {
  margin: 0 22px 14px; padding: 9px 12px; background: var(--sky-soft);
  border: 1px dashed #b8dcf0; border-radius: 9px; color: #2c6f93;
  font-family: var(--font-mono); font-size: 11px; cursor: pointer; word-break: break-all;
}
.share-link:hover { background: #dbeeFa; }
.empty-cell { text-align: center; color: var(--ink-4); padding: 26px !important; font-family: var(--font-display); }
.page-empty { padding: 48px 20px; text-align: center; color: var(--ink-3); font-family: var(--font-display); font-size: 14px; }
</style>

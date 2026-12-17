<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import FolderTree from './components/FolderTree.vue';
import NoteList from './components/NoteList.vue';
import TagBar from './components/TagBar.vue';
import MarkdownEditor from './components/MarkdownEditor.vue';
import { useNoteStore } from './stores/notes';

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

const newTag = ref('');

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
  createNote();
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
  if (window.confirm(`删除「${note.title}」？该笔记将从列表移除。`)) deleteNote(note.id);
}

function handleFolderChange(event: Event): void {
  const note = selectedNote.value;
  if (!note) return;
  setNoteFolder(note.id, (event.target as HTMLSelectElement).value || null);
  ensureVisibleSelection();
}

function handleTitleInput(event: Event): void {
  const note = selectedNote.value;
  if (note) updateTitle(note.id, (event.target as HTMLInputElement).value);
}

function handleContent(value: string): void {
  if (selectedNote.value) updateContent(selectedNote.value.id, value);
}

function handleAddTag(): void {
  const note = selectedNote.value;
  if (!note) return;
  addTag(note.id, newTag.value);
  newTag.value = '';
}

function onBeforeUnload(): void {
  flush();
}

onMounted(() => window.addEventListener('beforeunload', onBeforeUnload));
onBeforeUnmount(() => window.removeEventListener('beforeunload', onBeforeUnload));
</script>

<template>
  <div class="app-shell">
    <header class="topbar">
      <div class="brand">📝 笔记工作台</div>
      <div class="topbar-right">
        <span class="save-status" :class="{ saving: saveState === 'saving' }">
          <i class="status-dot" />
          {{ saveLabel }}{{ savedAtLabel ? ` · ${savedAtLabel}` : '' }}
        </span>
        <span class="shortcut-hint">Ctrl/Cmd + S 保存</span>
      </div>
    </header>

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
              <button class="danger-btn" title="删除当前笔记" @click="handleDelete">删除</button>
            </div>
          </div>

          <div class="tag-editor">
            <span
              v-for="tag in selectedNote.tags"
              :key="tag"
              class="editable-tag"
              @click="removeTag(selectedNote.id, tag)"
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
.workspace { flex: 1; min-height: 0; display: grid; grid-template-columns: 220px 290px minmax(0, 1fr); }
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

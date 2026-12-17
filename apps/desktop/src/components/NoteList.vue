<script setup lang="ts">
import type { Note } from '@vaultflow/shared-types';

const props = defineProps<{
  notes: Note[];
  selectedNoteId: string | null;
  searchQuery: string;
  folderPaths: Record<string, string>;
}>();

const emit = defineEmits<{
  select: [id: string];
  create: [];
  'update:searchQuery': [value: string];
}>();

function snippet(note: Note): string {
  return note.contentMd
    .replace(/```[\s\S]*?```/g, ' [代码块] ')
    .replace(/^#{1,6}\s+/gm, '')
    .replace(/[*_`>#\[\]()!]/g, '')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 80) || '空笔记';
}

function formatTime(value: string): string {
  const time = new Date(value);
  const now = new Date();
  const sameDay = time.toDateString() === now.toDateString();
  if (sameDay) return time.toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' });
  return time.toLocaleDateString('zh-CN', { month: '2-digit', day: '2-digit' });
}
</script>

<template>
  <section class="note-list">
    <div class="list-header">
      <input
        class="search-input"
        :value="props.searchQuery"
        placeholder="搜索标题或正文…"
        @input="emit('update:searchQuery', ($event.target as HTMLInputElement).value)"
      />
      <button class="new-btn" title="新建笔记" @click="emit('create')">＋</button>
    </div>
    <div class="list-meta">{{ props.notes.length }} 篇笔记</div>
    <div class="list-body">
      <button
        v-for="note in props.notes"
        :key="note.id"
        class="note-item"
        :class="{ active: note.id === props.selectedNoteId }"
        @click="emit('select', note.id)"
      >
        <div class="item-title">{{ note.title || '未命名笔记' }}</div>
        <div class="item-snippet">{{ snippet(note) }}</div>
        <div class="item-footer">
          <span class="folder-path">{{ note.folderId ? folderPaths[note.folderId] ?? '未分类' : '未分类' }}</span>
          <span class="item-time">{{ formatTime(note.updatedAt) }}</span>
        </div>
        <div v-if="note.tags.length" class="item-tags">
          <span v-for="tag in note.tags.slice(0, 3)" :key="tag" class="tag-chip">#{{ tag }}</span>
        </div>
      </button>
      <div v-if="!props.notes.length" class="empty-hint">没有匹配的笔记</div>
    </div>
  </section>
</template>

<style scoped>
.note-list { display: flex; flex-direction: column; height: 100%; border-right: 1px solid #e5e7eb; }
.list-header { display: flex; gap: 6px; padding: 10px; border-bottom: 1px solid #f3f4f6; }
.search-input {
  flex: 1; min-width: 0; height: 30px; border: 1px solid #d1d5db; border-radius: 6px;
  padding: 0 9px; font-size: 13px; outline: none;
}
.search-input:focus { border-color: #3b82f6; box-shadow: 0 0 0 2px #dbeafe; }
.new-btn {
  flex: 0 0 30px; height: 30px; border: 0; border-radius: 6px; background: #2563eb;
  color: #fff; font-size: 17px; cursor: pointer;
}
.new-btn:hover { background: #1d4ed8; }
.list-meta { padding: 6px 12px; font-size: 11px; color: #9ca3af; }
.list-body { flex: 1; overflow-y: auto; padding: 0 6px 10px; }
.note-item {
  display: block; width: 100%; margin-bottom: 4px; padding: 9px 10px;
  border: 0; border-radius: 7px; background: transparent; text-align: left;
  cursor: pointer; color: #374151;
}
.note-item:hover { background: #f3f4f6; }
.note-item.active { background: #e8efff; }
.item-title {
  font-size: 13px; font-weight: 600; color: #1f2937;
  white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
}
.item-snippet {
  margin-top: 3px; font-size: 12px; color: #6b7280; line-height: 1.35;
  display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden;
}
.item-footer { display: flex; justify-content: space-between; gap: 8px; margin-top: 6px; font-size: 11px; color: #9ca3af; }
.folder-path { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.item-time { flex: 0 0 auto; }
.item-tags { display: flex; flex-wrap: wrap; gap: 4px; margin-top: 6px; }
.tag-chip { font-size: 10px; color: #1d4ed8; background: #dbeafe; border-radius: 4px; padding: 1px 5px; }
.empty-hint { padding: 24px 0; text-align: center; font-size: 12px; color: #9ca3af; }
</style>

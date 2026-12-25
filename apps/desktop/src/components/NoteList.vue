<script setup lang="ts">
import type { Note } from '@vaultflow/shared-types';

const props = defineProps<{
  notes: Note[];
  selectedNoteId: string | null;
  searchQuery: string;
  folderPaths: Record<string, string>;
  selectionMode?: boolean;
  selectedIds?: string[];
}>();

const emit = defineEmits<{
  select: [id: string];
  create: [];
  fold: [];
  'update:searchQuery': [value: string];
  'update:selectionMode': [value: boolean];
  'toggle-select': [id: string];
  'select-all': [];
  'export-selected': [];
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
      <div class="search-wrap">
        <svg class="search-icon" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" aria-hidden="true">
          <circle cx="8.8" cy="8.8" r="5.3" /><path d="M12.8 12.8l4 4" />
        </svg>
        <input
          class="search-input"
          :value="props.searchQuery"
          placeholder="检索标题或正文…"
          @input="emit('update:searchQuery', ($event.target as HTMLInputElement).value)"
        />
      </div>
      <button class="new-btn" title="新建笔记" @click="emit('create')">＋</button>
      <button
        class="fold-btn"
        :class="{ picking: props.selectionMode }"
        :title="props.selectionMode ? '退出多选' : '多选笔记以批量导出'"
        @click="emit('update:selectionMode', !props.selectionMode)"
      >
        <svg v-if="!props.selectionMode" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M12.5 5l-5 5 5 5" />
        </svg>
        <svg v-else viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M4 5.5h11v11H4zM7 10.5l2 2 4-4" />
        </svg>
      </button>
    </div>
    <div v-if="props.selectionMode" class="pick-bar">
      <span>已选 <b>{{ props.selectedIds?.length ?? 0 }}</b> 篇</span>
      <div class="pick-actions">
        <button class="pick-link" @click="emit('select-all')">全选</button>
        <button class="pick-export" :disabled="!props.selectedIds?.length" @click="emit('export-selected')">批量导出</button>
        <button class="pick-link" @click="emit('update:selectionMode', false)">完成</button>
      </div>
    </div>
    <div class="list-meta"><span class="eyebrow">NOTES</span><span>{{ props.notes.length }} 篇</span></div>
    <div class="list-body">
      <button
        v-for="note in props.notes"
        :key="note.id"
        class="note-item"
        :class="{ active: note.id === props.selectedNoteId, picked: props.selectionMode && props.selectedIds?.includes(note.id) }"
        @click="props.selectionMode ? emit('toggle-select', note.id) : emit('select', note.id)"
      >
        <span v-if="props.selectionMode" class="pick-box" :class="{ checked: props.selectedIds?.includes(note.id) }">
          <svg v-if="props.selectedIds?.includes(note.id)" viewBox="0 0 14 14" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 7.5l2.5 2.5L11 4.5" /></svg>
        </span>
        <div class="item-main">
          <div class="item-title">{{ note.title || '未命名笔记' }}</div>
          <div class="item-snippet">{{ snippet(note) }}</div>
          <div class="item-footer">
            <span class="folder-path">{{ note.folderId ? folderPaths[note.folderId] ?? '未分类' : '未分类' }}</span>
            <span class="item-time">{{ formatTime(note.updatedAt) }}</span>
          </div>
          <div v-if="note.tags.length" class="item-tags">
            <span v-for="tag in note.tags.slice(0, 3)" :key="tag" class="tag-chip">#{{ tag }}</span>
          </div>
        </div>
      </button>
      <div v-if="!props.notes.length" class="empty-hint">没有匹配的笔记</div>
    </div>
  </section>
</template>

<style scoped>
.note-list {
  width: 292px; flex: 0 0 292px; display: flex; flex-direction: column; height: 100%;
  border-right: 1px solid var(--line); background: rgba(255, 255, 255, .6);
}
.list-header { display: flex; gap: 7px; padding: 12px 10px 10px; }
.fold-btn {
  flex: 0 0 22px; width: 22px; height: 33px; display: grid; place-items: center; padding: 0;
  border: 0; border-radius: 7px; background: transparent; color: var(--ink-3); cursor: pointer;
  transition: background .16s ease, color .16s ease;
}
.fold-btn:hover { background: var(--sea-soft); color: var(--sea-deep); }
.fold-btn.picking { background: var(--sea-soft); color: var(--sea-deep); }
.fold-btn svg { width: 14px; height: 14px; }
.pick-bar {
  display: flex; align-items: center; justify-content: space-between; gap: 6px;
  margin: 0 10px 8px; padding: 7px 9px; border-radius: 9px;
  background: linear-gradient(120deg, #eef9fc, #e8f6f4); border: 1px solid #cce6ee;
  font-size: 11px; color: var(--ink-2);
}
.pick-bar b { color: var(--sea-deep); font-family: var(--font-mono); }
.pick-actions { display: flex; align-items: center; gap: 5px; }
.pick-link { border: 0; background: transparent; color: var(--sea-deep); font-size: 11px; cursor: pointer; padding: 2px 4px; }
.pick-link:hover { text-decoration: underline; }
.pick-export { border: 0; border-radius: 7px; padding: 4px 9px; background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; font-size: 11px; cursor: pointer; }
.pick-export:disabled { opacity: .4; cursor: default; }
.search-wrap { position: relative; flex: 1; min-width: 0; }
.search-icon { position: absolute; left: 10px; top: 50%; transform: translateY(-50%); width: 14px; height: 14px; color: var(--ink-4); pointer-events: none; }
.search-input {
  width: 100%; height: 33px; border: 1px solid var(--line); border-radius: 9px;
  padding: 0 10px 0 29px; font-size: 12px; background: var(--sheet);
}
.search-input:focus { border-color: var(--sea); }
.new-btn {
  flex: 0 0 33px; height: 33px; border: 0; border-radius: 9px;
  background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; font-size: 17px; line-height: 1;
  box-shadow: 0 2px 8px rgba(43, 144, 163, .2);
  transition: transform .16s ease, box-shadow .16s ease;
}
.new-btn:hover { transform: translateY(-1px); box-shadow: 0 4px 12px rgba(43, 144, 163, .28); }
.list-meta {
  display: flex; align-items: center; justify-content: space-between;
  padding: 4px 12px 9px; font-family: var(--font-mono); font-size: 10px; color: var(--ink-4);
}
.list-body { flex: 1; overflow-y: auto; padding: 0 7px 12px; }
.note-item {
  position: relative; display: flex; align-items: flex-start; gap: 8px; width: 100%; margin-bottom: 6px; padding: 11px 11px 10px 13px;
  border: 1px solid transparent; border-radius: 10px; background: transparent;
  text-align: left; cursor: pointer; color: var(--ink-2);
  transition: background .16s ease, border-color .16s ease, box-shadow .16s ease;
}
.note-item:hover { background: var(--sheet); border-color: var(--line-soft); }
.note-item.active {
  background: var(--sheet); border-color: #c9e4ec;
  box-shadow: 0 3px 10px rgba(43, 144, 163, .1), inset 3px 0 0 var(--sea);
}
.note-item.picked { background: #edf8fb; border-color: #a9d8e5; }
.item-main { flex: 1; min-width: 0; }
.pick-box {
  flex: 0 0 16px; width: 16px; height: 16px; margin-top: 2px; display: grid; place-items: center;
  border: 1.5px solid #9fc8d6; border-radius: 5px; background: var(--sheet); color: #fff;
}
.pick-box.checked { border-color: var(--sea); background: var(--sea); }
.pick-box svg { width: 11px; height: 11px; }
.item-title {
  font-family: var(--font-display); font-size: 13.5px; font-weight: 600; color: var(--ink);
  white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
}
.note-item.active .item-title { color: var(--sea-deep); }
.item-snippet {
  margin-top: 4px; font-size: 11.5px; color: var(--ink-3); line-height: 1.5;
  display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden;
}
.item-footer {
  display: flex; justify-content: space-between; gap: 8px; margin-top: 8px;
  padding-top: 6px; border-top: 1px dashed var(--line-soft);
  font-family: var(--font-mono); font-size: 10px; color: var(--ink-4);
}
.folder-path { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.item-time { flex: 0 0 auto; }
.item-tags { display: flex; flex-wrap: wrap; gap: 4px; margin-top: 7px; }
.tag-chip { font-size: 10px; color: var(--leaf-deep); background: var(--leaf-soft); border-radius: 10px; padding: 1px 7px; }
.empty-hint { padding: 28px 0; text-align: center; font-family: var(--font-display); font-size: 13px; color: var(--ink-4); }
</style>

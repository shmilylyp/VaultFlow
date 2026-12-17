<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue';
import type { Folder, Note } from '@workbench/shared-types';
import { INBOX_ID } from '../stores/notes';

const props = defineProps<{
  folders: Folder[];
  notes: Note[];
  selectedFolderId: string | null;
}>();

const emit = defineEmits<{
  select: [id: string | null];
  create: [name: string, parentId: string | null];
  delete: [id: string];
}>();

interface FolderRow {
  folder: Folder;
  depth: number;
  hasChildren: boolean;
}

const expanded = ref<Set<string>>(new Set(props.folders.map((folder) => folder.id)));
// undefined 表示未处于新建状态；null 表示在根目录新建。
const creatingUnder = ref<string | null | undefined>(undefined);
const newName = ref('');
const inputEl = ref<HTMLInputElement | null>(null);

const totalCount = computed(() => props.notes.filter((note) => !note.isDeleted).length);

const rows = computed<FolderRow[]>(() => {
  const children = new Map<string | null, Folder[]>();
  for (const folder of props.folders) {
    const key = folder.parentId ?? null;
    const list = children.get(key) ?? [];
    list.push(folder);
    children.set(key, list);
  }
  const result: FolderRow[] = [];
  const visit = (parentId: string | null, depth: number) => {
    for (const folder of children.get(parentId) ?? []) {
      const nested = children.get(folder.id) ?? [];
      result.push({ folder, depth, hasChildren: nested.length > 0 });
      if (expanded.value.has(folder.id)) visit(folder.id, depth + 1);
    }
  };
  visit(null, 0);
  return result;
});

function countIn(folderId: string): number {
  return props.notes.filter((note) => !note.isDeleted && note.folderId === folderId).length;
}

function toggle(folderId: string): void {
  const next = new Set(expanded.value);
  if (next.has(folderId)) next.delete(folderId);
  else next.add(folderId);
  expanded.value = next;
}

function startCreate(parentId: string | null): void {
  creatingUnder.value = parentId;
  newName.value = '';
  void nextTick(() => inputEl.value?.focus());
}

function confirmCreate(): void {
  if (creatingUnder.value === undefined) return;
  const clean = newName.value.trim();
  if (clean) emit('create', clean, creatingUnder.value ?? null);
  creatingUnder.value = undefined;
  newName.value = '';
}

function cancelCreate(): void {
  creatingUnder.value = undefined;
  newName.value = '';
}

watch(creatingUnder, (value) => {
  if (value !== undefined) void nextTick(() => inputEl.value?.focus());
});
</script>

<template>
  <section class="folder-tree">
    <div class="section-title">
      <span>目录</span>
      <button class="icon-btn" title="新建根目录" @click="startCreate(null)">＋</button>
    </div>

    <button
      class="tree-row root-row"
      :class="{ active: selectedFolderId === null }"
      @click="emit('select', null)"
    >
      <span class="chevron placeholder" />
      <span class="folder-name">📚 全部笔记</span>
      <span class="count">{{ totalCount }}</span>
    </button>

    <template v-for="row in rows" :key="row.folder.id">
      <div
        class="tree-row"
        :class="{ active: selectedFolderId === row.folder.id }"
        :style="{ paddingLeft: `${8 + row.depth * 14}px` }"
      >
        <button
          class="chevron"
          :class="{ placeholder: !row.hasChildren }"
          :disabled="!row.hasChildren"
          @click="toggle(row.folder.id)"
        >{{ expanded.has(row.folder.id) ? '▾' : '▸' }}</button>
        <button class="folder-label" @click="emit('select', row.folder.id)">
          <span class="folder-name">{{ expanded.has(row.folder.id) ? '📂' : '📁' }} {{ row.folder.name }}</span>
          <span class="count">{{ countIn(row.folder.id) }}</span>
        </button>
        <button class="icon-btn" title="在此新建子目录" @click="startCreate(row.folder.id)">＋</button>
        <button
          v-if="row.folder.id !== INBOX_ID"
          class="icon-btn danger"
          title="删除目录（笔记移入收件箱）"
          @click="emit('delete', row.folder.id)"
        >×</button>
      </div>

      <div
        v-if="creatingUnder === row.folder.id"
        class="tree-row create-row"
        :style="{ paddingLeft: `${22 + row.depth * 14}px` }"
      >
        <input
          ref="inputEl"
          v-model="newName"
          class="name-input"
          placeholder="子目录名称"
          @keydown.enter.prevent="confirmCreate"
          @keydown.esc.prevent="cancelCreate"
        />
        <button class="icon-btn" title="确定" @click="confirmCreate">✓</button>
        <button class="icon-btn" title="取消" @click="cancelCreate">×</button>
      </div>
    </template>

    <div v-if="creatingUnder === null" class="tree-row create-row">
      <input
        ref="inputEl"
        v-model="newName"
        class="name-input"
        placeholder="根目录名称"
        @keydown.enter.prevent="confirmCreate"
        @keydown.esc.prevent="cancelCreate"
      />
      <button class="icon-btn" title="确定" @click="confirmCreate">✓</button>
      <button class="icon-btn" title="取消" @click="cancelCreate">×</button>
    </div>
  </section>
</template>

<style scoped>
.folder-tree { padding: 10px 8px; }
.section-title {
  display: flex; align-items: center; justify-content: space-between;
  padding: 0 6px 6px; font-size: 12px; color: #6b7280; font-weight: 600;
}
.tree-row {
  display: flex; align-items: center; gap: 2px; width: 100%; min-height: 28px;
  border: 0; border-radius: 6px; background: transparent; color: #374151;
  padding-right: 6px; font-size: 13px; text-align: left;
}
.tree-row:hover { background: #f3f4f6; }
.tree-row.active { background: #e8efff; color: #1d4ed8; }
.root-row { padding-left: 8px; }
.chevron {
  flex: 0 0 18px; border: 0; background: transparent; color: #9ca3af;
  font-size: 11px; padding: 0; cursor: pointer;
}
.chevron.placeholder { cursor: default; visibility: hidden; }
.folder-label {
  flex: 1; display: flex; align-items: center; justify-content: space-between;
  gap: 4px; min-width: 0; border: 0; background: transparent; color: inherit;
  font: inherit; padding: 0; cursor: pointer;
}
.folder-name { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.count { flex: 0 0 auto; font-size: 11px; color: #9ca3af; }
.icon-btn {
  flex: 0 0 20px; height: 20px; border: 0; border-radius: 4px;
  background: transparent; color: #6b7280; cursor: pointer; line-height: 1;
}
.icon-btn:hover { background: #e5e7eb; }
.icon-btn.danger:hover { color: #dc2626; }
.create-row { padding: 3px 6px 3px 22px; }
.name-input {
  flex: 1; min-width: 0; height: 24px; border: 1px solid #d1d5db;
  border-radius: 4px; padding: 0 6px; font-size: 12px; outline: none;
}
.name-input:focus { border-color: #3b82f6; }
</style>

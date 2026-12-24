<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue';
import type { Folder, Note } from '@vaultflow/shared-types';
import { INBOX_ID } from '../stores/notes';

const props = defineProps<{
  folders: Folder[];
  notes: Note[];
  selectedFolderId: string | null;
  collapsed: boolean;
}>();

const emit = defineEmits<{
  'update:collapsed': [value: boolean];
  fold: [];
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

watch(() => props.collapsed, (value) => {
  if (value) cancelCreate();
});
</script>

<template>
  <section class="folder-tree">
    <div class="section-title">
      <button
        class="title-toggle"
        :title="props.collapsed ? '展开目录' : '折叠目录'"
        @click="emit('update:collapsed', !props.collapsed)"
      >
        <svg class="fold-chevron" :class="{ folded: props.collapsed }" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M6 8l4 4 4-4" />
        </svg>
        <span class="eyebrow">DIRECTORY · 目录</span>
      </button>
      <div class="title-actions">
        <button class="icon-btn" title="新建根目录" @click="startCreate(null)">＋</button>
        <button class="fold-btn" title="向左折叠目录与标签" @click="emit('fold')">
          <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d="M12.5 5l-5 5 5 5" />
          </svg>
        </button>
      </div>
    </div>

    <div v-if="!props.collapsed" class="tree-body">
    <button
      class="tree-row root-row"
      :class="{ active: selectedFolderId === null }"
      @click="emit('select', null)"
    >
      <span class="chevron placeholder" />
      <svg class="folder-icon" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.4" stroke-linejoin="round" aria-hidden="true">
        <path d="M2.5 5.5h5l1.5 1.8h8.5v8.7a1 1 0 0 1-1 1h-13a1 1 0 0 1-1-1z" />
        <path d="M2.5 5.5V4.8a1 1 0 0 1 1-1h3.2l1.3 1.5" />
      </svg>
      <span class="folder-name">全部笔记</span>
      <span class="count">{{ totalCount }}</span>
    </button>

    <template v-for="row in rows" :key="row.folder.id">
      <div
        class="tree-row"
        :class="{ active: selectedFolderId === row.folder.id }"
        :style="{ paddingLeft: `${10 + row.depth * 14}px` }"
      >
        <button
          class="chevron"
          :class="{ placeholder: !row.hasChildren }"
          :disabled="!row.hasChildren"
          @click="toggle(row.folder.id)"
        >{{ expanded.has(row.folder.id) ? '▾' : '▸' }}</button>
        <button class="folder-label" @click="emit('select', row.folder.id)">
          <svg class="folder-icon" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.4" stroke-linejoin="round" aria-hidden="true">
            <path
              :d="expanded.has(row.folder.id)
                ? 'M2.5 6.2a1.5 1.5 0 0 1 1.5-1.5h3.6l1.5 1.8h6.9a1.5 1.5 0 0 1 1.5 1.5v7.3a1.5 1.5 0 0 1-1.5 1.5H4a1.5 1.5 0 0 1-1.5-1.5z'
                : 'M2.5 6.2a1.5 1.5 0 0 1 1.5-1.5h3.6l1.5 1.8h6.9a1.5 1.5 0 0 1 1.5 1.5v7.3a1.5 1.5 0 0 1-1.5 1.5H4a1.5 1.5 0 0 1-1.5-1.5zM2.5 8.5h15'"
              :class="{ open: expanded.has(row.folder.id) }"
            />
          </svg>
          <span class="folder-name">{{ row.folder.name }}</span>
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
    </div>
  </section>
</template>

<style scoped>
.folder-tree { padding: 14px 10px 10px; }
.section-title {
  display: flex; align-items: center; justify-content: space-between;
  padding: 0 6px 10px;
}
.title-actions { display: flex; align-items: center; gap: 2px; }
.fold-btn {
  flex: 0 0 22px; width: 22px; height: 22px; display: grid; place-items: center; padding: 0;
  border: 0; border-radius: 6px; background: transparent; color: var(--ink-3); cursor: pointer;
  transition: background .16s ease, color .16s ease;
}
.fold-btn:hover { background: var(--sea-soft); color: var(--sea-deep); }
.fold-btn svg { width: 14px; height: 14px; }
.title-toggle {
  display: inline-flex; align-items: center; gap: 5px; padding: 0;
  border: 0; background: transparent; color: var(--ink-3); cursor: pointer;
  transition: color .16s ease;
}
.title-toggle:hover { color: var(--sea-deep); }
.fold-chevron { width: 13px; height: 13px; transition: transform .2s ease; }
.fold-chevron.folded { transform: rotate(-90deg); }
.tree-row {
  position: relative;
  display: flex; align-items: center; gap: 4px; width: 100%; min-height: 32px;
  border: 0; border-radius: 9px; background: transparent; color: var(--ink-2);
  padding-right: 4px; font-size: 12.5px; text-align: left;
  transition: background .15s ease, color .15s ease, box-shadow .15s ease;
}
.tree-row:hover { background: rgba(255, 255, 255, .78); }
.tree-row.active {
  background: var(--sheet);
  color: var(--sea-deep);
  box-shadow: 0 2px 8px rgba(43, 144, 163, .1), inset 3px 0 0 var(--sea);
}
.root-row { padding-left: 10px; }
.chevron {
  flex: 0 0 16px; border: 0; background: transparent; color: var(--ink-4);
  font-size: 10px; padding: 0; cursor: pointer;
}
.chevron.placeholder { cursor: default; visibility: hidden; }
.folder-icon { flex: 0 0 15px; width: 15px; height: 15px; color: var(--sky); }
.tree-row.active .folder-icon { color: var(--sea); }
.folder-icon.open { color: var(--leaf); }
.folder-label {
  flex: 1; display: flex; align-items: center; justify-content: space-between;
  gap: 5px; min-width: 0; border: 0; background: transparent; color: inherit;
  font: inherit; padding: 0; cursor: pointer;
}
.folder-name { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.count { flex: 0 0 auto; font-family: var(--font-mono); font-size: 10px; color: var(--ink-4); }
.icon-btn {
  flex: 0 0 20px; height: 20px; border: 0; border-radius: 6px;
  background: transparent; color: var(--ink-3); cursor: pointer; line-height: 1;
  opacity: 0; transition: opacity .15s ease, background .15s ease, color .15s ease;
}
.tree-row:hover .icon-btn, .tree-row.active .icon-btn, .section-title .icon-btn { opacity: 1; }
.icon-btn:hover { background: var(--sea-soft); color: var(--sea-deep); }
.icon-btn.danger:hover { color: #c96a5b; background: #fff1ee; }
.create-row { padding: 4px 6px 4px 22px; }
.name-input {
  flex: 1; min-width: 0; height: 26px; border: 1px solid var(--line-strong);
  border-radius: 7px; padding: 0 7px; font-size: 12px; outline: none;
}
.name-input:focus { border-color: var(--sea); }
</style>

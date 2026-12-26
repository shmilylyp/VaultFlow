import { computed, ref, watch } from 'vue';
import type { Folder, Note } from '@vaultflow/shared-types';
import { useWritingCoins } from './writingCoins';

/**
 * 桌面端本地优先笔记仓库（第 2 周）。
 * 本地存储为桌面端的真相源；远端同步在第 3 周接入 SyncStorageAdapter。
 */
const NOTES_KEY = 'workbench.notes.v1';
const FOLDERS_KEY = 'workbench.folders.v1';
const SAVE_DELAY_MS = 600;
export const INBOX_ID = 'inbox';

export type SaveState = 'saved' | 'saving';

function createId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`;
}

function hashText(text: string): string {
  let hash = 2166136261;
  for (let i = 0; i < text.length; i += 1) {
    hash ^= text.charCodeAt(i);
    hash = Math.imul(hash, 16777619);
  }
  return (hash >>> 0).toString(16).padStart(8, '0');
}

function deriveTitle(markdown: string): string {
  const line = markdown.split('\n').map((s) => s.trim()).find((s) => s.length > 0) ?? '';
  return line.replace(/^#{1,6}\s*/, '').replace(/[*_`>]/g, '').slice(0, 60) || '未命名笔记';
}

function readStored<T>(key: string): T | null {
  try {
    const raw = localStorage.getItem(key);
    return raw ? (JSON.parse(raw) as T) : null;
  } catch {
    return null;
  }
}

function writeStored(key: string, value: unknown): void {
  try {
    localStorage.setItem(key, JSON.stringify(value));
  } catch {
    // 隐私模式或配额不足时仍保持内存态可用
  }
}

function seedNotes(): Note[] {
  const now = new Date().toISOString();
  const content = [
    '# 欢迎使用 VaultFlow',
    '',
    'VaultFlow 是一个本地优先的 Markdown 笔记工作台。左侧是目录树与标签，中间是笔记列表，右侧是编辑器。',
    '',
    '## 试试这些操作',
    '',
    '- 点击「新建笔记」创建第一篇笔记',
    '- 在目录树中建立文件夹并拖动笔记归属',
    '- 输入 `#标签` 或在顶部标签栏添加标签',
    '- 按 `Ctrl/Cmd + S` 立即保存到本地',
    '',
    '```java',
    'public class Hello {',
    '    public static void main(String[] args) {',
    '        System.out.println("Hello, notes!");',
    '    }',
    '}',
    '```',
    '',
    '编辑器内置代码高亮、标题快捷键与分屏预览。',
  ].join('\n');
  return [{
    id: createId(),
    userId: 'local',
    title: '欢迎使用 VaultFlow',
    contentMd: content,
    folderId: INBOX_ID,
    tags: ['入门', 'Markdown'],
    version: 1,
    contentHash: hashText(content),
    isDeleted: false,
    createdAt: now,
    updatedAt: now,
  }];
}

function initialFolders(): Folder[] {
  const stored = readStored<Folder[]>(FOLDERS_KEY);
  if (Array.isArray(stored) && stored.length > 0) return stored;
  return [{ id: INBOX_ID, name: '收件箱', parentId: null, createdAt: new Date().toISOString() }];
}

function initialNotes(): Note[] {
  const stored = readStored<Note[]>(NOTES_KEY);
  if (Array.isArray(stored)) return stored;
  return seedNotes();
}

const notes = ref<Note[]>(initialNotes());
const writingCoins = useWritingCoins();
const folders = ref<Folder[]>(initialFolders());
const selectedNoteId = ref<string | null>(notes.value[0]?.id ?? null);
const selectedFolderId = ref<string | null>(null);
const selectedTag = ref<string | null>(null);
const searchQuery = ref('');
const saveState = ref<SaveState>('saved');
const lastSavedAt = ref<string | null>(null);
let saveTimer: ReturnType<typeof setTimeout> | null = null;

function descendantFolderIds(folderId: string): Set<string> {
  const result = new Set<string>([folderId]);
  let changed = true;
  while (changed) {
    changed = false;
    for (const folder of folders.value) {
      if (folder.parentId && result.has(folder.parentId) && !result.has(folder.id)) {
        result.add(folder.id);
        changed = true;
      }
    }
  }
  return result;
}

const folderPaths = computed<Record<string, string>>(() => {
  const byId = new Map(folders.value.map((folder) => [folder.id, folder]));
  const paths: Record<string, string> = {};
  for (const folder of folders.value) {
    const names: string[] = [];
    let current: Folder | undefined = folder;
    while (current) {
      names.unshift(current.name);
      current = current.parentId ? byId.get(current.parentId) : undefined;
    }
    paths[folder.id] = names.join(' / ');
  }
  return paths;
});

const tagCounts = computed<{ name: string; count: number }[]>(() => {
  const counts = new Map<string, number>();
  for (const note of notes.value) {
    if (note.isDeleted) continue;
    for (const tag of note.tags) counts.set(tag, (counts.get(tag) ?? 0) + 1);
  }
  return [...counts.entries()]
    .map(([name, count]) => ({ name, count }))
    .sort((a, b) => b.count - a.count || a.name.localeCompare(b.name, 'zh-CN'));
});

const filteredNotes = computed<Note[]>(() => {
  const query = searchQuery.value.trim().toLowerCase();
  const scope = selectedFolderId.value ? descendantFolderIds(selectedFolderId.value) : null;
  return notes.value
    .filter((note) => {
      if (note.isDeleted) return false;
      if (scope && !(note.folderId && scope.has(note.folderId))) return false;
      if (selectedTag.value && !note.tags.includes(selectedTag.value)) return false;
      if (!query) return true;
      return note.title.toLowerCase().includes(query) || note.contentMd.toLowerCase().includes(query);
    })
    .sort((a, b) => b.updatedAt.localeCompare(a.updatedAt));
});

const selectedNote = computed<Note | null>(
  () => notes.value.find((note) => note.id === selectedNoteId.value && !note.isDeleted) ?? null,
);

function touch(note: Note): void {
  note.updatedAt = new Date().toISOString();
  note.version += 1;
  note.contentHash = hashText(note.contentMd);
}

function flush(): void {
  if (saveTimer) {
    clearTimeout(saveTimer);
    saveTimer = null;
  }
  writeStored(NOTES_KEY, notes.value);
  writeStored(FOLDERS_KEY, folders.value);
  lastSavedAt.value = new Date().toISOString();
  saveState.value = 'saved';
}

function scheduleSave(): void {
  saveState.value = 'saving';
  if (saveTimer) clearTimeout(saveTimer);
  saveTimer = setTimeout(flush, SAVE_DELAY_MS);
}

watch([notes, folders], scheduleSave, { deep: true });

function selectNote(id: string | null): void {
  selectedNoteId.value = id;
}

function createNote(folderId: string | null = selectedFolderId.value): Note {
  const now = new Date().toISOString();
  const note: Note = {
    id: createId(),
    userId: 'local',
    title: '未命名笔记',
    contentMd: '',
    folderId: folderId ?? INBOX_ID,
    tags: [],
    version: 1,
    contentHash: hashText(''),
    isDeleted: false,
    createdAt: now,
    updatedAt: now,
  };
  notes.value.unshift(note);
  selectedNoteId.value = note.id;
  selectedTag.value = null;
  searchQuery.value = '';
  return note;
}

function updateContent(id: string, contentMd: string): void {
  const note = notes.value.find((item) => item.id === id);
  if (!note || note.contentMd === contentMd) return;
  note.contentMd = contentMd;
  if (!note.title || note.title === '未命名笔记') note.title = deriveTitle(contentMd);
  touch(note);
}

function updateTitle(id: string, title: string): void {
  const note = notes.value.find((item) => item.id === id);
  if (!note || note.title === title) return;
  note.title = title;
  touch(note);
}

function setNoteFolder(id: string, folderId: string | null): void {
  const note = notes.value.find((item) => item.id === id);
  if (!note || note.folderId === folderId) return;
  note.folderId = folderId;
  touch(note);
}

function addTag(id: string, tag: string): void {
  const note = notes.value.find((item) => item.id === id);
  const normalized = tag.trim().replace(/^#+/, '');
  if (!note || !normalized || note.tags.includes(normalized)) return;
  note.tags.push(normalized);
  touch(note);
}

function removeTag(id: string, tag: string): void {
  const note = notes.value.find((item) => item.id === id);
  if (!note) return;
  note.tags = note.tags.filter((item) => item !== tag);
  touch(note);
}

function deleteNote(id: string): void {
  const note = notes.value.find((item) => item.id === id);
  if (!note) return;
  note.isDeleted = true;
  writingCoins.removeNote(id);
  touch(note);
  if (selectedNoteId.value === id) {
    selectedNoteId.value = filteredNotes.value[0]?.id ?? null;
  }
}

/** 远端拉取落本地：第 4 周再做冲突副本，此处按时间戳取较新一方。 */
function upsertFromSync(note: Note): void {
  const index = notes.value.findIndex((item) => item.id === note.id);
  if (index < 0) {
    notes.value.push({ ...note });
    return;
  }
  if (note.updatedAt >= notes.value[index].updatedAt) {
    if (note.isDeleted) writingCoins.removeNote(note.id);
    else writingCoins.reconcileRemoteNote(note.id, note.contentMd);
    notes.value[index] = { ...note };
  }
}

function restoreImportedNote(note: Note): void {
  let parentId: string | null = null;
  const segments = (note.folderId ?? '').split('/').map((part) => part.trim()).filter(Boolean);
  let id = '';
  for (const segment of segments) {
    id = id ? id + '/' + segment : segment;
    if (!folders.value.some((folder) => folder.id === id)) {
      folders.value.push({ id, name: segment, parentId, createdAt: new Date().toISOString() });
    }
    parentId = id;
  }
  upsertFromSync({ ...note, folderId: parentId ?? INBOX_ID });
}

function markDeletedFromSync(id: string, updatedAt: string): void {
  const note = notes.value.find((item) => item.id === id);
  if (!note) return;
  note.isDeleted = true;
  writingCoins.removeNote(id);
  note.updatedAt = updatedAt;
}

function createFolder(name: string, parentId: string | null): Folder | null {
  const clean = name.trim();
  if (!clean) return null;
  const folder: Folder = {
    id: createId(),
    name: clean,
    parentId,
    createdAt: new Date().toISOString(),
  };
  folders.value.push(folder);
  return folder;
}

function deleteFolder(id: string): void {
  if (id === INBOX_ID) return;
  const scope = descendantFolderIds(id);
  for (const note of notes.value) {
    if (note.folderId && scope.has(note.folderId)) setNoteFolder(note.id, INBOX_ID);
  }
  folders.value = folders.value.filter((folder) => !scope.has(folder.id));
  if (selectedFolderId.value && scope.has(selectedFolderId.value)) selectedFolderId.value = null;
}

export function useNoteStore() {
  return {
    notes,
    folders,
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
    upsertFromSync,
    restoreImportedNote,
    markDeletedFromSync,
    createFolder,
    deleteFolder,
    flush,
  };
}

import { computed, ref } from 'vue';
import { api } from '../api/client';

/** 可保存的目标目录：Inbox 固定项 + 现有笔记用到的 folderId（第 7 周）。 */
const folders = ref<string[]>(['inbox']);
const loaded = ref(false);

const folderOptions = computed(() => folders.value.map((id) => (id === 'inbox' ? 'Inbox 收件箱' : id)));

/** 从已同步笔记里提取目录 id，供采集结果选择目标目录。 */
async function loadFolders(): Promise<void> {
  if (loaded.value) return;
  try {
    const result = await api.listNotes(1, 100);
    const ids = new Set<string>(['inbox']);
    for (const note of result.records) {
      if (!note.isDeleted && note.folderId) ids.add(note.folderId);
    }
    folders.value = [...ids];
    loaded.value = true;
  } catch {
    // 目录加载失败不影响采集，保留 Inbox 默认项
  }
}

interface SaveDraft {
  title: string;
  contentMd: string;
  folderId: string;
  tags: string[];
}

/** 识别结果预览编辑后保存为笔记；返回新笔记 id。 */
async function saveCapture(draft: SaveDraft): Promise<string> {
  const created = await api.createNote({
    title: draft.title.trim() || '未命名记录',
    contentMd: draft.contentMd.trim(),
    folderId: draft.folderId || 'inbox',
    tags: draft.tags,
  });
  return created.id;
}

/** 由目录下拉索引取 folderId。 */
function folderIdAt(index: number): string {
  return folders.value[index] ?? 'inbox';
}

export function useCaptureStore() {
  return { folders, folderOptions, loaded, loadFolders, saveCapture, folderIdAt };
}

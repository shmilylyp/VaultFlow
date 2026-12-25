import { ref } from 'vue';
import { ApiClient } from '@vaultflow/api-sdk';
import type { Note } from '@vaultflow/shared-types';
import { getApiBaseUrl } from '../apiBase';

/** 本地文件保存与「打开所在目录」的桌面端共享状态。 */
const TOKEN_KEY = 'workbench.token.v1';
const api = new ApiClient({
  baseUrl: () => getApiBaseUrl(),
  getToken: () => localStorage.getItem(TOKEN_KEY),
});

const directory = ref('');
const defaultDirectory = ref('');
const lastFilePath = ref<string | null>(null);
const status = ref('');
const busy = ref(false);

async function loadConfig(loggedIn: boolean): Promise<void> {
  if (!loggedIn) return;
  try {
    const config = await api.localFilesConfig();
    defaultDirectory.value = config.defaultDirectory;
    if (!directory.value) directory.value = config.defaultDirectory;
    lastFilePath.value = config.lastFilePath;
  } catch {
    status.value = '未连接到本地文件服务，保存将使用浏览器下载';
  }
}

function browserDownload(title: string, content: string): void {
  const blob = new Blob([content], { type: 'text/markdown;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = `${title.replace(/[\\/:*?"<>|]/g, '_') || '未命名笔记'}.md`;
  a.click();
  URL.revokeObjectURL(url);
}

async function saveNote(note: Note, folderPath: string | undefined, loggedIn: boolean): Promise<string> {
  busy.value = true;
  status.value = '';
  try {
    if (!loggedIn) throw new Error('未登录');
    const result = await api.saveLocalFile({
      title: note.title,
      content: note.contentMd,
      folderPath,
      directory: directory.value.trim() || undefined,
    });
    lastFilePath.value = result.filePath;
    directory.value = result.directory;
    defaultDirectory.value = result.directory;
    status.value = `已保存：${result.filePath}`;
    return `已保存到本地：${result.fileName}`;
  } catch (e) {
    if (!loggedIn) {
      browserDownload(note.title, note.contentMd);
      status.value = '已通过浏览器下载；登录后可一键打开所在目录。';
      return status.value;
    }
    status.value = `保存失败：${String(e)}`;
    throw e;
  } finally {
    busy.value = false;
  }
}

async function exportNotes(notes: Note[], folderPaths: Record<string, string>, loggedIn: boolean): Promise<string> {
  const active = notes.filter((note) => !note.isDeleted);
  if (!active.length) return '没有可导出的笔记';
  busy.value = true;
  status.value = '';
  try {
    if (!loggedIn) throw new Error('请先登录后导出');
    const result = await api.exportLocalNotes({
      directory: directory.value.trim() || undefined,
      notes: active.map((note) => ({
        title: note.title,
        contentMd: note.contentMd,
        folderPath: note.folderId ? folderPaths[note.folderId] : undefined,
      })),
    });
    directory.value = result.directory;
    defaultDirectory.value = result.directory;
    lastFilePath.value = result.files.at(-1) ?? null;
    status.value = `已导出 ${result.count} 篇到：${result.directory}`;
    return `已导出 ${result.count} 篇笔记到本地目录`;
  } catch (e) {
    status.value = `导出失败：${String(e)}`;
    throw e;
  } finally {
    busy.value = false;
  }
}

async function reveal(): Promise<string> {
  const path = lastFilePath.value;
  if (!path) {
    status.value = '请先保存一次文件，再打开所在目录';
    return status.value;
  }
  busy.value = true;
  try {
    const result = await api.revealLocalFile(path);
    status.value = `已打开目录：${result.directory}`;
    return status.value;
  } catch (e) {
    status.value = `打开失败：${String(e)}`;
    throw e;
  } finally {
    busy.value = false;
  }
}

export function useLocalFiles() {
  return { directory, defaultDirectory, lastFilePath, status, busy, loadConfig, saveNote, exportNotes, reveal };
}

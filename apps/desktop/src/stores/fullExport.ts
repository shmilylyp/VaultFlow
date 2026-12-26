/** 一键全量导出：本地全部笔记 + 服务端附件打包为标准 Markdown 文件夹 ZIP，彻底消除数据锁定担忧。 */
import { ApiClient } from '@vaultflow/api-sdk';
import type { AttachmentView, Note } from '@vaultflow/shared-types';
import { getApiBaseUrl } from '../apiBase';
import { createZip, downloadBlob, safeFileName, type VirtualFile } from './export';

const TOKEN_KEY = 'workbench.token.v1';
const api = new ApiClient({ baseUrl: () => getApiBaseUrl(), getToken: () => localStorage.getItem(TOKEN_KEY) });

function frontmatter(note: Note, folderPath: string): string {
  const lines = [
    '---',
    `title: ${JSON.stringify(note.title || '未命名笔记')}`,
    `tags: [${(note.tags || []).map((t) => JSON.stringify(t)).join(', ')}]`,
  ];
  if (folderPath) lines.push(`folder: ${JSON.stringify(folderPath)}`);
  if (note.createdAt) lines.push(`created: ${JSON.stringify(note.createdAt)}`);
  if (note.updatedAt) lines.push(`updated: ${JSON.stringify(note.updatedAt)}`);
  lines.push('---', '');
  return lines.join('\n');
}

function rewriteAttachments(markdown: string, attachmentMap: Map<string, string>, depth: number): string {
  return (markdown || '').replace(
    /(?:https?:\/\/[^\s"'()]+)?\/api\/upload\/([A-Za-z0-9]+)\/file/g,
    (original, id: string) => attachmentMap.has(id) ? `${'../'.repeat(depth)}attachments/${id}-${encodeURIComponent(attachmentMap.get(id)!)}` : original,
  );
}

export function buildFullBackupFiles(
  notes: Note[],
  folderPaths: Record<string, string>,
  attachments: AttachmentView[],
  blobs: Map<string, Uint8Array>,
): VirtualFile[] {
  const active = notes.filter((n) => !n.isDeleted);
  const attachmentMap = new Map<string, string>();
  for (const a of attachments) if (blobs.has(a.id)) attachmentMap.set(a.id, safeFileName(a.filename));

  const files: VirtualFile[] = [];
  const used = new Set<string>(['readme.md']);
  for (const note of active) {
    const folder = note.folderId ? folderPaths[note.folderId] || '' : '';
    const dirs = folder.split('/').map((s) => s.trim()).filter(Boolean).map(safeFileName).join('/');
    const base = safeFileName(note.title);
    let name = `${base}.md`;
    let index = 2;
    while (used.has((dirs ? `${dirs}/${name}` : name).toLowerCase())) {
      name = `${base}-${index}.md`;
      index += 1;
    }
    const path = dirs ? `${dirs}/${name}` : name;
    used.add(path.toLowerCase());
    const body = rewriteAttachments(note.contentMd || '', attachmentMap, dirs ? dirs.split('/').length : 0);
    files.push({ path, content: `${frontmatter(note, folder)}${body}` });
  }

  for (const a of attachments) {
    const data = blobs.get(a.id);
    if (!data) continue;
    files.push({
      path: `attachments/${a.id}-${safeFileName(a.filename)}`,
      content: '',
      data,
    });
  }

  const missing = attachments.filter((a) => !blobs.has(a.id)).map((a) => a.filename);
  const stamp = new Date().toISOString();
  const readme = [
    '# VaultFlow 全量备份',
    '',
    `- 导出时间：${stamp}`,
    `- 笔记：${active.length} 篇（标准 Markdown + YAML 元数据）`,
    `- 附件：${files.filter((f) => f.path.startsWith('attachments/')).length} 个`,
    '',
    ...(missing.length ? [`- 未备份附件：${missing.join('、')}`, ''] : []),
    '所有文件均为开放格式，可直接导入 Obsidian / Typora / Joplin / VS Code 等任意工具。',
    '',
  ].join('\n');
  files.push({ path: 'README.md', content: readme });
  files.push({
    path: 'manifest.json',
    content: `${JSON.stringify({
      product: 'VaultFlow',
      exportedAt: stamp,
      noteCount: active.length,
      attachmentCount: files.filter((f) => f.path.startsWith('attachments/')).length,
      format: 'markdown-folder-zip',
      missingAttachments: missing,
    }, null, 2)}\n`,
  });
  return files;
}

function stampName(): string {
  const now = new Date();
  const p = (n: number) => String(n).padStart(2, '0');
  return `VaultFlow-全量备份-${now.getFullYear()}${p(now.getMonth() + 1)}${p(now.getDate())}-${p(now.getHours())}${p(now.getMinutes())}${p(now.getSeconds())}.zip`;
}

/** 一键全量备份：优先本地笔记，附带服务端/对象存储中的图片、语音附件。 */
export async function runFullBackup(notes: Note[], folderPaths: Record<string, string>): Promise<string> {
  const active = notes.filter((n) => !n.isDeleted);
  if (!active.length) throw new Error('当前没有可导出的笔记');
  let attachments: AttachmentView[] = [];
  const blobs = new Map<string, Uint8Array>();
  let warning = '';
  try {
    attachments = await api.listAttachments();
    for (const a of attachments) {
      try {
        const blob = await api.fetchAttachmentBlob(a.id);
        blobs.set(a.id, new Uint8Array(await blob.arrayBuffer()));
      } catch { /* 单个附件失败不阻断整体备份 */ }
    }
  } catch {
    warning = '（后端未连接，仅打包本地笔记）';
  }
  if (attachments.length > blobs.size) warning += `（${attachments.length - blobs.size} 个附件下载失败，备份不完整）`;
  const files = buildFullBackupFiles(active, folderPaths, attachments, blobs);
  const name = stampName();
  downloadBlob(createZip(files), name);
  return `已一键全量导出 ${active.length} 篇笔记 + ${blobs.size} 个附件为 ${name}${warning}`;
}

export function useFullBackup() {
  return { runFullBackup, buildFullBackupFiles };
}

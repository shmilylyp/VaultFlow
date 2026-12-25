import { ApiClient } from '@vaultflow/api-sdk';
import { escapeHtml, renderBasic, renderForPlatform, type TargetPlatform } from '@vaultflow/markdown-core';
import type { Note } from '@vaultflow/shared-types';
import { getApiBaseUrl } from '../apiBase';

export type ExportFormat = 'md' | 'html' | 'txt' | 'json' | 'platform';
export type ExportPlatform = TargetPlatform;
export type ExportDestination = 'download-zip' | 'download-merged' | 'disk-files' | 'disk-zip';

export interface ExportOptions {
  format: ExportFormat;
  platform: ExportPlatform;
  frontmatter: boolean;
  folderStructure: boolean;
  destination: ExportDestination;
  directory?: string;
}

export interface VirtualFile {
  path: string;
  content: string;
  /** 二进制附件内容（一键全量备份时直接打入 ZIP） */
  data?: Uint8Array;
}

export interface RenderedNote {
  content: string;
  ext: string;
  mime: string;
}

export const FORMAT_META: Record<ExportFormat, { label: string; ext: string; desc: string }> = {
  md: { label: 'Markdown', ext: '.md', desc: '原文 .md，可选 YAML 元数据' },
  html: { label: '独立网页', ext: '.html', desc: '完整 HTML，含样式，可打印为 PDF' },
  txt: { label: '纯文本', ext: '.txt', desc: '去除 Markdown 标记的正文' },
  json: { label: '结构化 JSON', ext: '.json', desc: '含标题、标签、目录与正文' },
  platform: { label: '平台排版', ext: '.html', desc: '公众号 / 知乎 / 掘金 / CSDN 内联样式' },
};

export const PLATFORM_NAMES: Record<ExportPlatform, string> = {
  wechat: '微信公众号',
  zhihu: '知乎',
  juejin: '掘金',
  csdn: 'CSDN',
};

const TOKEN_KEY = 'workbench.token.v1';
const api = new ApiClient({ baseUrl: () => getApiBaseUrl(), getToken: () => localStorage.getItem(TOKEN_KEY) });

export function safeFileName(raw: string): string {
  const clean = (raw || '未命名笔记')
    .replace(/[\\/:*?"<>|\x00-\x1f]/g, '_')
    .replace(/\s+/g, ' ')
    .trim()
    .replace(/[. ]+$/, '')
    .slice(0, 100);
  if (!clean) return '未命名笔记';
  return /^(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])$/i.test(clean) ? `_${clean}` : clean;
}

function yamlValue(value: string): string {
  return JSON.stringify(value ?? '');
}

function frontmatterOf(note: Note, folderPath?: string): string {
  const lines = [
    '---',
    `title: ${yamlValue(note.title)}`,
    `tags: [${(note.tags || []).map(yamlValue).join(', ')}]`,
  ];
  if (folderPath) lines.push(`folder: ${yamlValue(folderPath)}`);
  if (note.createdAt) lines.push(`created: ${yamlValue(note.createdAt)}`);
  if (note.updatedAt) lines.push(`updated: ${yamlValue(note.updatedAt)}`);
  lines.push('---', '');
  return lines.join('\n');
}

function toPlainText(markdown: string): string {
  return (markdown || '')
    .replace(/\r\n?/g, '\n')
    .replace(/```[\s\S]*?```/g, (block) => block.replace(/^```\s*\w*\s*\n?/, '').replace(/\n?```$/, ''))
    .replace(/!\[([^\]]*)\]\([^)]*\)/g, '$1')
    .replace(/\[([^\]]+)]\([^)]*\)/g, '$1')
    .replace(/^#{1,6}\s+/gm, '')
    .replace(/^\s*[-*+]\s+/gm, '· ')
    .replace(/^\s*\d+\.\s+/gm, '· ')
    .replace(/[*_`~>|]/g, '')
    .replace(/\n{3,}/g, '\n\n')
    .trim();
}

function htmlDocument(title: string, body: string, extraStyle = ''): string {
  return `<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<title>${escapeHtml(title)}</title>
<style>
:root{--ink:#1e3a46;--ink-2:#385966;--ink-3:#6c8792;--sea:#2b90a3;--line:#d8e8ef;--bg:#f1f9fd;--card:#fff}
*{box-sizing:border-box}
body{margin:0;padding:36px 20px;background:linear-gradient(180deg,var(--bg),#e8f5f9);color:var(--ink);font:15px/1.85 -apple-system,BlinkMacSystemFont,"PingFang SC","Microsoft YaHei",sans-serif}
.doc{max-width:820px;margin:0 auto;padding:38px 44px;background:var(--card);border:1px solid var(--line);border-radius:14px;box-shadow:0 12px 36px rgba(43,144,163,.1)}
.doc h1{font-family:"Noto Serif SC","Songti SC",serif;font-size:26px;color:var(--ink);margin:0 0 8px;padding-bottom:14px;border-bottom:1px solid var(--line)}
.doc h2{font-family:"Noto Serif SC","Songti SC",serif;font-size:20px;color:var(--sea);margin:28px 0 12px}
.doc h3{font-size:16px;color:var(--ink);margin:20px 0 8px}
.doc p,.doc li{color:var(--ink-2)}
.doc a{color:var(--sea);text-decoration:none}
.doc img{max-width:100%;height:auto;border-radius:8px}
.doc blockquote{margin:16px 0;padding:10px 16px;border-left:3px solid var(--sea);background:#f1f9fd;color:var(--ink-2)}
.doc pre{overflow-x:auto;padding:14px 16px;border-radius:10px;background:#f3f8fa;border:1px solid var(--line);font:12.5px/1.6 Consolas,Monaco,monospace}
.doc code{padding:1px 5px;border-radius:4px;background:#eef6f9;font:12.5px Consolas,Monaco,monospace}
.doc pre code{padding:0;background:none}
.doc table{width:100%;border-collapse:collapse;margin:16px 0}
.doc th,.doc td{padding:8px 12px;border:1px solid var(--line);text-align:left;font-size:13.5px}
.doc th{background:#f1f9fd;color:var(--ink)}
.doc hr{border:0;border-top:1px solid var(--line);margin:26px 0}
.meta{font-size:12px;color:var(--ink-3);margin-bottom:24px}
.toc{padding:14px 18px;margin-bottom:26px;border-radius:10px;background:#f6fbfd;border:1px solid var(--line-soft,var(--line))}
.toc-title{font-size:12px;font-weight:700;color:var(--sea);letter-spacing:.08em;margin-bottom:8px}
.toc a{display:block;margin:4px 0;font-size:13px}
article+article{margin-top:48px;padding-top:36px;border-top:2px solid var(--line)}
@media print{body{padding:0;background:#fff}.doc{border:0;box-shadow:none;padding:0;max-width:none}}
${extraStyle}
</style>
</head>
<body><main class="doc">${body}</main></body>
</html>`;
}

export function renderNote(note: Note, options: ExportOptions, folderPath?: string): RenderedNote {
  const { format, platform, frontmatter } = options;
  const title = note.title || '未命名笔记';
  if (format === 'md') {
    return {
      content: `${frontmatter ? frontmatterOf(note, folderPath) : ''}${note.contentMd || ''}`,
      ext: '.md',
      mime: 'text/markdown;charset=utf-8',
    };
  }
  if (format === 'txt') {
    return {
      content: `${title}\n${'='.repeat(Math.max(6, Math.min(title.length, 40)))}\n\n${toPlainText(note.contentMd)}\n`,
      ext: '.txt',
      mime: 'text/plain;charset=utf-8',
    };
  }
  if (format === 'json') {
    return {
      content: `${JSON.stringify(note, null, 2)}\n`,
      ext: '.json',
      mime: 'application/json;charset=utf-8',
    };
  }
  if (format === 'platform') {
    return {
      content: htmlDocument(title, `<h1>${escapeHtml(title)}</h1>\n${renderForPlatform(note.contentMd, { platform })}`),
      ext: '.html',
      mime: 'text/html;charset=utf-8',
    };
  }
  const meta = [folderPath ? `目录：${escapeHtml(folderPath)}` : '', `更新于 ${escapeHtml(new Date(note.updatedAt).toLocaleString('zh-CN'))}`]
    .filter(Boolean)
    .join(' · ');
  return {
    content: htmlDocument(title, `<h1>${escapeHtml(title)}</h1>${meta ? `<div class="meta">${meta}</div>` : ''}\n${renderBasic(note.contentMd)}`),
    ext: '.html',
    mime: 'text/html;charset=utf-8',
  };
}

/** 将笔记列表渲染为带路径的虚拟文件列表（自动去重文件名）。 */
export function buildVirtualFiles(
  notes: Note[],
  options: ExportOptions,
  folderPaths: Record<string, string>,
): VirtualFile[] {
  const used = new Set<string>();
  const result: VirtualFile[] = [];
  for (const note of notes) {
    const folder = note.folderId ? folderPaths[note.folderId] ?? '' : '';
    const rendered = renderNote(note, options, folder);
    const dirs = options.folderStructure && folder
      ? folder.split('/').map((s) => safeFileName(s.trim())).filter(Boolean).join('/')
      : '';
    const base = safeFileName(note.title);
    let name = `${base}${rendered.ext}`;
    let index = 2;
    while (used.has(`${dirs}/${name}`.toLowerCase())) {
      name = `${base}-${index}${rendered.ext}`;
      index += 1;
    }
    const path = dirs ? `${dirs}/${name}` : name;
    used.add(path.toLowerCase());
    result.push({ path, content: rendered.content });
  }
  return result;
}

/** 合并为单个文件，适合快速归档或发给他人。 */
export function buildMergedFile(
  notes: Note[],
  options: ExportOptions,
  folderPaths: Record<string, string>,
): { filename: string; content: string; mime: string } {
  const stamp = new Date().toISOString().slice(0, 10);
  const { format, platform } = options;
  const ext = FORMAT_META[format].ext;
  const filename = `VaultFlow-导出-${stamp}${ext}`;
  const items = notes.map((note, i) => ({
    note,
    index: i + 1,
    folder: note.folderId ? folderPaths[note.folderId] ?? '' : '',
    rendered: renderNote(note, options, note.folderId ? folderPaths[note.folderId] : undefined),
  }));

  if (format === 'json') {
    return {
      filename,
      content: `${JSON.stringify(notes, null, 2)}\n`,
      mime: 'application/json;charset=utf-8',
    };
  }
  if (format === 'txt') {
    const content = items
      .map(({ note, index, folder, rendered }) =>
        `${index}. ${note.title || '未命名笔记'}${folder ? `（${folder}）` : ''}\n${'-'.repeat(40)}\n${toPlainText(note.contentMd)}\n`)
      .join('\n');
    return { filename, content, mime: 'text/plain;charset=utf-8' };
  }
  if (format === 'md') {
    const body = items
      .map(({ note, folder, rendered }) => {
        const header = `## ${note.title || '未命名笔记'}${folder ? ` · ${folder}` : ''}\n\n`;
        const text = options.frontmatter
          ? rendered.content
          : (note.contentMd || '').trim();
        return `${header}${text}`;
      })
      .join('\n\n---\n\n');
    return {
      filename,
      content: `# VaultFlow 笔记导出\n\n> 共 ${notes.length} 篇 · ${new Date().toLocaleString('zh-CN')}\n\n${body}\n`,
      mime: 'text/markdown;charset=utf-8',
    };
  }
  const toc = items.map(({ note, index }) =>
    `<a href="#note-${index}">${index}. ${escapeHtml(note.title || '未命名笔记')}</a>`).join('');
  const sections = items.map(({ note, index, folder, rendered }) => {
    const inner = format === 'platform'
      ? renderForPlatform(note.contentMd, { platform })
      : renderBasic(note.contentMd);
    const meta = folder ? `<div class="meta">目录：${escapeHtml(folder)}</div>` : '';
    return `<article id="note-${index}"><h1>${index}. ${escapeHtml(note.title || '未命名笔记')}</h1>${meta}${inner}</article>`;
  }).join('\n');
  const body = `<h1>VaultFlow 笔记导出</h1><div class="meta">共 ${notes.length} 篇 · ${escapeHtml(new Date().toLocaleString('zh-CN'))}</div><nav class="toc"><div class="toc-title">目录</div>${toc}</nav>${sections}`;
  return { filename, content: htmlDocument(filename.replace(/\.html$/, ''), body), mime: 'text/html;charset=utf-8' };
}

const CRC_TABLE = (() => {
  const table = new Uint32Array(256);
  for (let n = 0; n < 256; n += 1) {
    let c = n;
    for (let k = 0; k < 8; k += 1) c = (c & 1) ? (0xedb88320 ^ (c >>> 1)) : (c >>> 1);
    table[n] = c >>> 0;
  }
  return table;
})();

function crc32(bytes: Uint8Array): number {
  let c = 0xffffffff;
  for (const byte of bytes) c = CRC_TABLE[(c ^ byte) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}

/** 标准 ZIP（store 无压缩，UTF-8 文件名），无第三方依赖，离线可用。 */
export function createZip(files: VirtualFile[]): Blob {
  const encoder = new TextEncoder();
  const locals: Uint8Array[] = [];
  const centrals: Uint8Array[] = [];
  let offset = 0;

  for (const file of files) {
    const name = encoder.encode(file.path.replace(/^\/+/, ''));
    const data = file.data ?? encoder.encode(file.content);
    const crc = crc32(data);

    const local = new Uint8Array(30 + name.length);
    const lv = new DataView(local.buffer);
    lv.setUint32(0, 0x04034b50, true);
    lv.setUint16(4, 20, true);
    lv.setUint16(6, 0x0800, true);
    lv.setUint16(8, 0, true);
    lv.setUint32(14, crc, true);
    lv.setUint32(18, data.length, true);
    lv.setUint32(22, data.length, true);
    lv.setUint16(26, name.length, true);
    local.set(name, 30);
    locals.push(local, data);

    const central = new Uint8Array(46 + name.length);
    const cv = new DataView(central.buffer);
    cv.setUint32(0, 0x02014b50, true);
    cv.setUint16(4, 20, true);
    cv.setUint16(6, 20, true);
    cv.setUint16(8, 0x0800, true);
    cv.setUint16(10, 0, true);
    cv.setUint32(16, crc, true);
    cv.setUint32(20, data.length, true);
    cv.setUint32(24, data.length, true);
    cv.setUint16(28, name.length, true);
    cv.setUint32(42, offset, true);
    central.set(name, 46);
    centrals.push(central);

    offset += local.length + data.length;
  }

  const centralSize = centrals.reduce((sum, part) => sum + part.length, 0);
  const eocd = new Uint8Array(22);
  const ev = new DataView(eocd.buffer);
  ev.setUint32(0, 0x06054b50, true);
  ev.setUint16(8, files.length, true);
  ev.setUint16(10, files.length, true);
  ev.setUint32(12, centralSize, true);
  ev.setUint32(16, offset, true);

  const parts = [...locals, ...centrals, eocd];
  const total = parts.reduce((sum, part) => sum + part.length, 0);
  const output = new Uint8Array(total);
  let pos = 0;
  for (const part of parts) {
    output.set(part, pos);
    pos += part.length;
  }
  return new Blob([output.buffer], { type: 'application/zip' });
}

export function downloadBlob(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function zipFilename(): string {
  const now = new Date();
  const stamp = `${now.getFullYear()}${String(now.getMonth() + 1).padStart(2, '0')}${String(now.getDate()).padStart(2, '0')}-${String(now.getHours()).padStart(2, '0')}${String(now.getMinutes()).padStart(2, '0')}${String(now.getSeconds()).padStart(2, '0')}`;
  return `VaultFlow-导出-${stamp}.zip`;
}

export async function runExport(
  notes: Note[],
  options: ExportOptions,
  folderPaths: Record<string, string>,
): Promise<string> {
  const active = notes.filter((note) => !note.isDeleted);
  if (!active.length) throw new Error('没有可导出的笔记');

  if (options.destination === 'download-merged') {
    const merged = buildMergedFile(active, options, folderPaths);
    downloadBlob(new Blob([merged.content], { type: merged.mime }), merged.filename);
    return `已导出 ${active.length} 篇为 ${merged.filename}`;
  }

  const files = buildVirtualFiles(active, options, folderPaths);

  if (options.destination === 'download-zip') {
    if (files.length === 1) {
      downloadBlob(new Blob([files[0].content], {
        type: active[0] ? renderNote(active[0], options, active[0].folderId ? folderPaths[active[0].folderId] : undefined).mime : 'text/plain;charset=utf-8',
      }), files[0].path.split('/').at(-1) || files[0].path);
      return `已导出 1 篇为 ${files[0].path.split('/').at(-1)}`;
    }
    const name = zipFilename();
    downloadBlob(createZip(files), name);
    return `已导出 ${files.length} 篇为 ${name}`;
  }

  const result = await api.exportLocalNotes({
    directory: options.directory?.trim() || undefined,
    bundle: options.destination === 'disk-zip' ? 'ZIP' : 'FILES',
    zipName: zipFilename(),
    files,
  });
  return `已导出 ${result.count} 篇到本机：${result.directory}${result.zip ? `（${result.zip}）` : ''}`;
}

export function useExport() {
  return { runExport, buildVirtualFiles, buildMergedFile, createZip, renderNote, FORMAT_META, PLATFORM_NAMES };
}

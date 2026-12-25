/**
 * Markdown 解析与多平台排版引擎。
 * 第 14 周：公众号 / 知乎 / 掘金 / CSDN 样式 HTML，一键复制与草稿推送。
 * 纯 TS 实现，无运行时依赖，桌面端与小程序端均可使用。
 */
export type TargetPlatform = 'wechat' | 'zhihu' | 'juejin' | 'csdn';

export interface RenderOptions {
  platform: TargetPlatform;
  /** 图片是否内联显示为宽度 100%（公众号编辑器友好）。 */
  inlineImages?: boolean;
}

export const PLATFORM_LABELS: Record<TargetPlatform, string> = {
  wechat: '微信公众号',
  zhihu: '知乎',
  juejin: '掘金',
  csdn: 'CSDN',
};

/** 转义 HTML 特殊字符，防止粘贴到平台编辑器时被当作标签执行。 */
export function escapeHtml(text: string): string {
  return text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

/** 基础 Markdown -> 语义 HTML（无平台样式），供编辑器预览与分享页使用。 */
export function renderBasic(markdown: string): string {
  return parseMarkdown(markdown, false);
}

/**
 * 多平台排版：按目标平台注入内联样式。
 * 公众号编辑器会剥离 class，因此样式一律内联；其余平台保留 class + 内联兜底。
 */
export function renderForPlatform(markdown: string, options: RenderOptions): string {
  const body = parseMarkdown(markdown, true);
  const s = PLATFORM_STYLES[options.platform];
  return `<section class="vf-article vf-${options.platform}" style="${s.wrapper}">${body}</section>`;
}

/** 提取纯文本摘要（草稿列表预览用）。 */
export function toPlainText(markdown: string, max = 140): string {
  const text = markdown
    .replace(/```[\s\S]*?```/g, ' ')
    .replace(/!\[[^\]]*]\([^)]*\)/g, ' ')
    .replace(/\[([^\]]+)]\([^)]*\)/g, '$1')
    .replace(/[#>*`~_|-]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
  return text.length > max ? `${text.slice(0, max)}…` : text;
}

interface PlatformStyle {
  wrapper: string;
  h2: string;
  h3: string;
  p: string;
  quote: string;
  pre: string;
  code: string;
  inlineCode: string;
  li: string;
  link: string;
  img: string;
  hr: string;
}

const BASE_FONT = 'font-size:16px;line-height:1.75;color:#333;word-break:break-word;';

const PLATFORM_STYLES: Record<TargetPlatform, PlatformStyle> = {
  wechat: {
    wrapper: `${BASE_FONT}font-family:-apple-system,BlinkMacSystemFont,'PingFang SC','Microsoft YaHei',sans-serif;`,
    h2: 'font-size:20px;font-weight:700;margin:28px 0 14px;padding-left:10px;border-left:4px solid #07c160;line-height:1.4;',
    h3: 'font-size:17px;font-weight:700;margin:22px 0 10px;line-height:1.4;',
    p: 'margin:0 0 16px;letter-spacing:.3px;',
    quote: 'margin:16px 0;padding:10px 14px;background:#f7f7f7;border-left:4px solid #d9d9d9;color:#666;',
    pre: 'margin:16px 0;padding:14px;background:#282c34;color:#abb2bf;border-radius:6px;overflow-x:auto;font-size:13px;line-height:1.6;',
    code: 'font-family:Menlo,Consolas,monospace;',
    inlineCode: 'padding:2px 5px;background:#f3f4f6;color:#c7254e;border-radius:3px;font-family:Menlo,Consolas,monospace;font-size:14px;',
    li: 'margin:6px 0;',
    link: 'color:#576b95;text-decoration:none;',
    img: 'max-width:100%;height:auto;display:block;margin:14px auto;border-radius:4px;',
    hr: 'margin:24px 0;border:0;border-top:1px solid #e5e7eb;',
  },
  zhihu: {
    wrapper: `${BASE_FONT}font-family:-apple-system,BlinkMacSystemFont,'PingFang SC',sans-serif;`,
    h2: 'font-size:21px;font-weight:600;margin:26px 0 14px;padding-bottom:8px;border-bottom:1px solid #ebebeb;',
    h3: 'font-size:18px;font-weight:600;margin:20px 0 10px;',
    p: 'margin:0 0 16px;',
    quote: 'margin:16px 0;padding:8px 16px;background:#f6f6f6;border-left:3px solid #8590a6;color:#646464;',
    pre: 'margin:16px 0;padding:14px;background:#f6f8fa;border:1px solid #e1e4e8;border-radius:4px;overflow-x:auto;font-size:13px;',
    code: 'font-family:Menlo,Consolas,monospace;color:#24292e;',
    inlineCode: 'padding:2px 5px;background:#f6f8fa;color:#d73a49;border-radius:3px;font-size:14px;',
    li: 'margin:6px 0;',
    link: 'color:#0066ff;text-decoration:none;',
    img: 'max-width:100%;height:auto;display:block;margin:14px 0;',
    hr: 'margin:24px 0;border:0;border-top:1px solid #ebebeb;',
  },
  juejin: {
    wrapper: `${BASE_FONT}font-family:-apple-system,BlinkMacSystemFont,'PingFang SC',sans-serif;`,
    h2: 'font-size:20px;font-weight:600;margin:26px 0 14px;padding-left:10px;border-left:4px solid #1e80ff;',
    h3: 'font-size:17px;font-weight:600;margin:20px 0 10px;',
    p: 'margin:0 0 16px;',
    quote: 'margin:16px 0;padding:10px 14px;background:#f4f4f5;border-left:4px solid #1e80ff;color:#6b7280;',
    pre: 'margin:16px 0;padding:14px;background:#1e1e1e;color:#d4d4d4;border-radius:6px;overflow-x:auto;font-size:13px;',
    code: 'font-family:Menlo,Consolas,monospace;',
    inlineCode: 'padding:2px 5px;background:#eef2ff;color:#1e80ff;border-radius:3px;font-size:14px;',
    li: 'margin:6px 0;',
    link: 'color:#1e80ff;text-decoration:none;',
    img: 'max-width:100%;height:auto;display:block;margin:14px 0;border-radius:4px;',
    hr: 'margin:24px 0;border:0;border-top:1px solid #e5e7eb;',
  },
  csdn: {
    wrapper: `${BASE_FONT}font-family:'Microsoft YaHei',-apple-system,sans-serif;`,
    h2: 'font-size:21px;font-weight:700;margin:26px 0 14px;padding-bottom:6px;border-bottom:2px solid #fc5531;',
    h3: 'font-size:18px;font-weight:700;margin:20px 0 10px;color:#333;',
    p: 'margin:0 0 16px;',
    quote: 'margin:16px 0;padding:10px 14px;background:#fff7f5;border-left:4px solid #fc5531;color:#666;',
    pre: 'margin:16px 0;padding:14px;background:#f5f5f5;border:1px solid #e5e5e5;border-radius:4px;overflow-x:auto;font-size:13px;',
    code: 'font-family:Consolas,Monaco,monospace;color:#333;',
    inlineCode: 'padding:2px 5px;background:#f5f5f5;color:#c7254e;border-radius:3px;font-size:14px;',
    li: 'margin:6px 0;',
    link: 'color:#fc5531;text-decoration:none;',
    img: 'max-width:100%;height:auto;display:block;margin:14px 0;',
    hr: 'margin:24px 0;border:0;border-top:1px solid #e5e5e5;',
  },
};

/** 将编辑器生成的引用式图片定义还原为内联图片，供平台发布解析。 */
function expandImageReferences(source: string): string {
  const defs = new Map<string, string>();
  const kept: string[] = [];
  let inFence = false;
  for (const line of source.split('\n')) {
    if (/^\s*```/.test(line)) {
      inFence = !inFence;
      kept.push(line);
      continue;
    }
    const def = !inFence && line.match(/^\s*\[(vf-img-\d+)\]:\s*(\S+)\s*$/);
    if (def) defs.set(def[1], def[2]);
    else kept.push(line);
  }
  if (!defs.size) return source;
  return kept.join('\n').replace(/!\[([^\]]*)\]\[(vf-img-\d+)\]/g, (all, alt: string, id: string) => {
    const url = defs.get(id);
    return url ? `![${alt}](${url})` : all;
  });
}

/** 将 Markdown 解析为 HTML。styled=true 时注入平台内联样式。 */
function parseMarkdown(markdown: string, styled: boolean): string {
  const source = expandImageReferences((markdown || '').replace(/\r\n?/g, '\n'));
  const style = PLATFORM_STYLES.wechat;
  const lines = source.split('\n');
  const out: string[] = [];
  let i = 0;

  while (i < lines.length) {
    const line = lines[i];

    if (/^\s*$/.test(line)) { i++; continue; }

    // 代码块
    const fence = line.match(/^\s*```\s*([\w+-]*)\s*$/);
    if (fence) {
      const lang = fence[1] || '';
      const buf: string[] = [];
      i++;
      while (i < lines.length && !/^\s*```\s*$/.test(lines[i])) { buf.push(lines[i]); i++; }
      if (i < lines.length) i++;
      const label = lang ? `<span style="font-size:11px;opacity:.6;">${escapeHtml(lang)}</span><br>` : '';
      out.push(styled
        ? `<pre style="${style.pre}">${label}<code style="${style.code}">${escapeHtml(buf.join('\n'))}</code></pre>`
        : `<pre><code class="language-${escapeHtml(lang)}">${escapeHtml(buf.join('\n'))}</code></pre>`);
      continue;
    }

    // 标题
    const heading = line.match(/^\s*(#{1,6})\s+(.*)$/);
    if (heading) {
      const level = Math.min(heading[1].length, 4);
      const inner = inline(heading[2], styled, style);
      if (styled) {
        const s = level === 2 ? style.h2 : level === 3 ? style.h3 : `font-size:${level === 1 ? 24 : 15}px;font-weight:700;margin:20px 0 10px;`;
        out.push(`<h${level} style="${s}">${inner}</h${level}>`);
      } else out.push(`<h${level}>${inner}</h${level}>`);
      i++;
      continue;
    }

    // 分隔线
    if (/^\s*(---+|\*\*\*+|___+)\s*$/.test(line)) {
      out.push(styled ? `<hr style="${style.hr}">` : '<hr>');
      i++;
      continue;
    }

    // 引用
    if (/^\s*>\s?/.test(line)) {
      const buf: string[] = [];
      while (i < lines.length && /^\s*>\s?/.test(lines[i])) {
        buf.push(lines[i].replace(/^\s*>\s?/, '')); i++;
      }
      const inner = inline(buf.join(' '), styled, style);
      out.push(styled ? `<blockquote style="${style.quote}">${inner}</blockquote>` : `<blockquote>${inner}</blockquote>`);
      continue;
    }

    // 表格
    if (/^\s*\|/.test(line) && i + 1 < lines.length && /^\s*\|[\s:|-]+\|\s*$/.test(lines[i + 1])) {
      const headerCells = splitRow(line);
      i += 2;
      const rows: string[][] = [];
      while (i < lines.length && /^\s*\|/.test(lines[i])) { rows.push(splitRow(lines[i])); i++; }
      const thead = headerCells.map((c) => inline(c, styled, style)).join('</th><th>');
      const tbody = rows.map((r) => `<tr>${r.map((c) => `<td>${inline(c, styled, style)}</td>`).join('')}</tr>`).join('');
      out.push(styled
        ? `<table style="width:100%;border-collapse:collapse;margin:16px 0;font-size:14px;"><thead><tr><th style="padding:8px;border:1px solid #e5e7eb;background:#f9fafb;">${thead}</th></tr></thead><tbody>${tbody}</tbody></table>`
        : `<table><thead><tr><th>${thead}</th></tr></thead><tbody>${tbody}</tbody></table>`);
      continue;
    }

    // 无序列表
    if (/^\s*[-*+]\s+/.test(line)) {
      const items: string[] = [];
      while (i < lines.length && /^\s*[-*+]\s+/.test(lines[i])) {
        items.push(inline(lines[i].replace(/^\s*[-*+]\s+/, ''), styled, style)); i++;
      }
      out.push(styled
        ? `<ul style="margin:10px 0;padding-left:24px;">${items.map((it) => `<li style="${style.li}">${it}</li>`).join('')}</ul>`
        : `<ul>${items.map((it) => `<li>${it}</li>`).join('')}</ul>`);
      continue;
    }

    // 有序列表
    if (/^\s*\d+[.)]\s+/.test(line)) {
      const items: string[] = [];
      while (i < lines.length && /^\s*\d+[.)]\s+/.test(lines[i])) {
        items.push(inline(lines[i].replace(/^\s*\d+[.)]\s+/, ''), styled, style)); i++;
      }
      out.push(styled
        ? `<ol style="margin:10px 0;padding-left:24px;">${items.map((it) => `<li style="${style.li}">${it}</li>`).join('')}</ol>`
        : `<ol>${items.map((it) => `<li>${it}</li>`).join('')}</ol>`);
      continue;
    }

    // 段落：连续非空行合并，软换行用 <br>
    const buf: string[] = [];
    while (i < lines.length && !/^\s*$/.test(lines[i]) && !isBlockStart(lines[i])) {
      buf.push(lines[i]); i++;
    }
    if (!buf.length) { i++; continue; }
    const inner = inline(buf.join('\n'), styled, style).replace(/\n/g, '<br>');
    out.push(styled ? `<p style="${style.p}">${inner}</p>` : `<p>${inner}</p>`);
  }

  return out.join('\n');
}

function isBlockStart(line: string): boolean {
  return /^\s*```/.test(line) || /^\s*#{1,6}\s+/.test(line) || /^\s*>\s?/.test(line)
    || /^\s*[-*+]\s+/.test(line) || /^\s*\d+[.)]\s+/.test(line)
    || /^\s*(---+|\*\*\*+|___+)\s*$/.test(line) || /^\s*\|/.test(line);
}

function splitRow(line: string): string[] {
  return line.trim().replace(/^\|/, '').replace(/\|$/, '').split('|').map((c) => c.trim());
}

/** 行内元素解析：先抽取行内代码占位，再转义并转换图片/链接/强调。 */
function inline(text: string, styled: boolean, style: PlatformStyle): string {
  const codes: string[] = [];
  let work = text.replace(/`([^`\n]+)`/g, (_all, code: string) => {
    codes.push(code);
    return `\u0000CODE${codes.length - 1}\u0000`;
  });
  work = escapeHtml(work);

  work = work.replace(/!\[([^\]]*)]\(([^)\s]+)\)/g, '<img src="$2" alt="$1">');
  work = work.replace(/\[([^\]]+)]\(([^)\s]+)\)/g, '<a href="$2">$1</a>');
  work = work.replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>');
  work = work.replace(/(^|[^*])\*([^*\n]+)\*/g, '$1<em>$2</em>');
  work = work.replace(/~~([^~]+)~~/g, '<del>$1</del>');

  if (styled) {
    work = work.replace(/<img src="([^"]*)" alt="([^"]*)">/g, `<img src="$1" alt="$2" style="${style.img}">`);
    work = work.replace(/<a href="([^"]*)">([^<]*)<\/a>/g, `<a href="$1" style="${style.link}">$2</a>`);
  }

  return work.replace(/\u0000CODE(\d+)\u0000/g, (_all, idx: string) => {
    const code = escapeHtml(codes[Number(idx)] || '');
    return styled ? `<code style="${style.inlineCode}">${code}</code>` : `<code>${code}</code>`;
  });
}

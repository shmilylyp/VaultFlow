/**
 * Markdown 解析与多平台排版引擎。
 * 第 14 周实现公众号/知乎/掘金/CSDN 样式转换；当前仅提供骨架接口。
 */
export type TargetPlatform = 'wechat' | 'zhihu' | 'juejin' | 'csdn';

export interface RenderOptions {
  platform: TargetPlatform;
  inlineImages?: boolean;
}

/** 基础 Markdown -> HTML（无样式），由编辑器/预览调用 */
export function renderBasic(markdown: string): string {
  const escaped = markdown
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;');
  return escaped
    .replace(/^### (.*)$/gm, '<h3>$1</h3>')
    .replace(/^## (.*)$/gm, '<h2>$1</h2>')
    .replace(/^# (.*)$/gm, '<h1>$1</h1>')
    .replace(/```([\s\S]*?)```/g, '<pre><code>$1</code></pre>')
    .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
    .replace(/\*(.+?)\*/g, '<em>$1</em>')
    .replace(/^- (.*)$/gm, '<li>$1</li>')
    .replace(/\n{2,}/g, '</p><p>')
    .replace(/^(?!<h|<li|<pre|<p)(.+)$/gm, '<p>$1</p>');
}

/** 多平台排版（第 14 周实现） */
export function renderForPlatform(markdown: string, options: RenderOptions): string {
  // TODO(week-14): 注入平台专属样式、代码块高亮、图片转 base64 或图床链接
  return renderBasic(markdown);
}

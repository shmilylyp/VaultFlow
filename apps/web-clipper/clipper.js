/* VaultFlow Web Clipper · 完整编辑页 */
const $ = (id) => document.getElementById(id);
let clip = null;

function status(text, isError) {
  const el = $('status');
  el.hidden = false;
  el.textContent = text;
  el.className = isError ? 'status error' : 'status';
}

async function persistConfig() {
  await VF.saveConfig({
    baseUrl: $('baseUrl').value.trim() || 'http://127.0.0.1:8090',
    token: $('token').value.trim(),
    folderId: $('folderId').value.trim() || 'clippings',
    tags: $('tags').value.trim() || '剪藏',
    aiSummary: $('aiSummary').checked,
    telemetryEnabled: $('telemetryEnabled').checked,
  });
}

async function summarize() {
  const cfg = await VF.loadConfig();
  const started = Date.now();
  $('summarize').disabled = true;
  try {
    status('正在调用 AI 总结…');
    const summary = await VF.mcpCall(cfg.baseUrl, cfg.token, 'summarize_content', { text: $('markdown').value.slice(0, 12000) });
    $('markdown').value = `## AI 摘要\n\n${summary}\n\n---\n\n` + $('markdown').value;
    status('AI 摘要已插入正文开头');
    void VF.trackTelemetry(cfg, 'mcp_call', { durationMs: Date.now() - started });
  } catch (e) {
    void VF.trackTelemetry(cfg, 'mcp_call', { durationMs: Date.now() - started, errorCode: 'MCP_SUMMARIZE_FAILED' });
    status(e.message || String(e), true);
  } finally {
    $('summarize').disabled = false;
  }
}

async function save() {
  const cfg = await VF.loadConfig();
  const started = Date.now();
  $('save').disabled = true;
  try {
    let contentMd = $('markdown').value.trim();
    if (cfg.aiSummary && !contentMd.startsWith('## AI 摘要')) {
      status('正在生成 AI 摘要…');
      const summary = await VF.mcpCall(cfg.baseUrl, cfg.token, 'summarize_content', { text: contentMd.slice(0, 12000) });
      contentMd = `## AI 摘要\n\n${summary}\n\n---\n\n${contentMd}`;
      void VF.trackTelemetry(cfg, 'mcp_call', { durationMs: Date.now() - started });
    }
    const header = `> 来源：${clip?.site || '网页'} · ${clip?.url || ''}${clip?.author ? ' · 作者：' + clip.author : ''}\n\n`;
    status('正在写入 VaultFlow…');
    const result = await VF.mcpCall(cfg.baseUrl, cfg.token, 'create_note', {
      title: $('title').value.trim() || '未命名剪藏',
      contentMd: header + contentMd,
      folderId: cfg.folderId,
      tags: cfg.tags,
    });
    status('已存入 VaultFlow：' + result);
    void VF.trackTelemetry(cfg, 'clip_result', { durationMs: Date.now() - started });
  } catch (e) {
    void VF.trackTelemetry(cfg, 'clip_result', { durationMs: Date.now() - started, errorCode: 'CLIP_FAILED' });
    status(e.message || String(e), true);
  } finally {
    $('save').disabled = false;
  }
}

(async () => {
  const cfg = await VF.loadConfig();
  $('baseUrl').value = cfg.baseUrl;
  $('token').value = cfg.token;
  $('folderId').value = cfg.folderId;
  $('tags').value = cfg.tags;
  $('aiSummary').checked = cfg.aiSummary;
  $('telemetryEnabled').checked = cfg.telemetryEnabled !== false;
  ['baseUrl', 'token', 'folderId', 'tags', 'aiSummary', 'telemetryEnabled'].forEach((id) => $(id).addEventListener('change', persistConfig));
  const stored = await chrome.storage.session.get('vfPending');
  clip = stored.vfPending || null;
  if (clip) {
    $('title').value = clip.title || '';
    $('markdown').value = clip.markdown || '';
    if (clip.selection) $('markdown').value += '\n\n---\n\n## 选中摘录\n\n' + clip.selection;
  }
  $('summarize').addEventListener('click', summarize);
  $('save').addEventListener('click', save);
})();

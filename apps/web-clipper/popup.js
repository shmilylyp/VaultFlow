/* VaultFlow Web Clipper · 弹窗逻辑 */
const $ = (id) => document.getElementById(id);
const statusEl = $('status');
let clip = null;

function status(text, isError) {
  statusEl.hidden = false;
  statusEl.textContent = text;
  statusEl.className = isError ? 'status error' : 'status';
}

async function extractPage() {
  const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
  if (!tab || !tab.id) throw new Error('未找到当前标签页');
  let res;
  try {
    res = await chrome.tabs.sendMessage(tab.id, { type: 'VF_EXTRACT' });
  } catch (_) {
    await chrome.scripting.executeScript({ target: { tabId: tab.id }, files: ['content.js'] });
    res = await chrome.tabs.sendMessage(tab.id, { type: 'VF_EXTRACT' });
  }
  if (!res || !res.ok) throw new Error((res && res.error) || '当前页面不支持剪藏（如 chrome://）');
  clip = res.data;
  $('title').value = clip.title;
  $('markdown').value = clip.markdown;
  $('site').textContent = `${clip.site} · ${clip.url.slice(0, 48)}`;
  await chrome.storage.session.set({ vfPending: clip });
}

async function persistConfig() {
  await VF.saveConfig({
    baseUrl: $('baseUrl').value.trim() || 'http://127.0.0.1:8090',
    token: $('token').value.trim(),
    folderId: $('folderId').value.trim() || 'clippings',
    tags: $('tags').value.trim() || '剪藏',
    aiSummary: $('aiSummary').checked,
  });
}

async function save() {
  const cfg = await VF.loadConfig();
  if (!cfg.token) { status('请先填写 PAT，并在 VaultFlow「外部 AI 接入」创建（read + write）', true); return; }
  $('save').disabled = true;
  try {
    const title = $('title').value.trim() || '未命名剪藏';
    let contentMd = $('markdown').value.trim();
    if (cfg.aiSummary) {
      status('正在调用 AI 总结…');
      const summary = await VF.mcpCall(cfg.baseUrl, cfg.token, 'summarize_content', { text: contentMd.slice(0, 12000) });
      contentMd = `## AI 摘要\n\n${summary}\n\n---\n\n## 原文\n\n${contentMd}`;
    }
    const header = `> 来源：${clip?.site || '网页'} · ${clip?.url || ''}${clip?.author ? ' · 作者：' + clip.author : ''}\n\n`;
    status('正在写入 VaultFlow…');
    const result = await VF.mcpCall(cfg.baseUrl, cfg.token, 'create_note', {
      title,
      contentMd: header + contentMd,
      folderId: cfg.folderId,
      tags: cfg.tags,
    });
    status('已存入 VaultFlow：' + result);
  } catch (e) {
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
  ['baseUrl', 'token', 'folderId', 'tags', 'aiSummary'].forEach((id) => {
    $(id).addEventListener('change', persistConfig);
  });
  $('extract').addEventListener('click', () => extractPage().catch((e) => status(e.message, true)));
  $('save').addEventListener('click', save);
  $('full').addEventListener('click', async () => {
    await persistConfig();
    await chrome.storage.session.set({ vfPending: clip });
    await chrome.tabs.create({ url: chrome.runtime.getURL('clipper.html') });
  });
  try { await extractPage(); } catch (e) { status(e.message, true); }
})();

/* VaultFlow Web Clipper · Service Worker */
chrome.runtime.onInstalled.addListener(() => {
  chrome.contextMenus.create({
    id: 'vf-clip',
    title: '剪藏到 VaultFlow',
    contexts: ['page', 'selection'],
  });
});

chrome.contextMenus.onClicked.addListener(async (info, tab) => {
  if (info.menuItemId !== 'vf-clip' || !tab || !tab.id) return;
  await openClipper(tab.id, info.selectionText || '');
});

async function openClipper(tabId, selectionText) {
  let payload;
  try {
    const res = await chrome.tabs.sendMessage(tabId, { type: 'VF_EXTRACT' });
    payload = res && res.ok ? res.data : null;
  } catch (_) { /* 页面尚未注入，下面主动注入 */ }
  if (!payload) {
    try {
      const [{ result }] = await chrome.scripting.executeScript({ target: { tabId }, files: ['content.js'] });
      const res = await chrome.tabs.sendMessage(tabId, { type: 'VF_EXTRACT' });
      payload = res && res.ok ? res.data : null;
    } catch (_) { /* 忽略 chrome:// 等受限页面 */ }
  }
  if (selectionText) payload = Object.assign(payload || {}, { selection: selectionText });
  await chrome.storage.session.set({ vfPending: payload || null });
  await chrome.tabs.create({ url: chrome.runtime.getURL('clipper.html') });
}

chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
  if (msg && msg.type === 'VF_OPEN_CLIPPER') {
    openClipper(msg.tabId || sender.tab?.id, msg.selectionText || '').then(() => sendResponse({ ok: true }))
      .catch((e) => sendResponse({ ok: false, error: String(e) }));
    return true;
  }
});

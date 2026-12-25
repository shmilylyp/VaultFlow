/* VaultFlow MCP 客户端：PAT 仅允许 /mcp 端点，写工具需 Pro 权益 + write scope */
(function (global) {
  let seq = 1;

  async function mcpCall(baseUrl, token, tool, args) {
    if (!token || !token.startsWith('vf_pat_')) {
      throw new Error('请填写以 vf_pat_ 开头的个人访问令牌（在 VaultFlow「外部 AI 接入」创建）');
    }
    const res = await fetch(baseUrl.replace(/\/+$/, '') + '/mcp', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + token },
      body: JSON.stringify({
        jsonrpc: '2.0', id: seq++, method: 'tools/call',
        params: { name: tool, arguments: args || {} },
      }),
    });
    const json = await res.json().catch(() => ({}));
    if (json.error) throw new Error(json.error.message || 'MCP 请求失败');
    const result = json.result || {};
    const text = (result.content || []).map((c) => c.text || '').join('\n');
    if (result.isError) throw new Error(text || '工具调用失败');
    return text;
  }

  async function loadConfig() {
    const cfg = await chrome.storage.sync.get({ baseUrl: 'http://127.0.0.1:8090', token: '', folderId: 'clippings', tags: '剪藏', aiSummary: true });
    return cfg;
  }

  function saveConfig(cfg) {
    return chrome.storage.sync.set(cfg);
  }

  global.VF = { mcpCall, loadConfig, saveConfig };
})(typeof window !== 'undefined' ? window : self);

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
    const cfg = await chrome.storage.sync.get({
      baseUrl: 'http://127.0.0.1:8090', token: '', folderId: 'clippings', tags: '剪藏', aiSummary: true,
      telemetryEnabled: true,
    });
    return cfg;
  }

  function saveConfig(cfg) {
    return chrome.storage.sync.set(cfg);
  }

  const ALLOWED_EVENTS = new Set(['app_start', 'license_activated', 'sync_result', 'clip_result', 'publish_result', 'mcp_call']);

  async function anonymousId() {
    const stored = await chrome.storage.local.get('vf_anonymous_id');
    if (stored.vf_anonymous_id) return stored.vf_anonymous_id;
    const id = (global.crypto && crypto.randomUUID)
      ? crypto.randomUUID()
      : 'vf-' + Date.now().toString(16) + '-' + Math.random().toString(16).slice(2);
    await chrome.storage.local.set({ vf_anonymous_id: id });
    return id;
  }

  /** 仅上报白名单枚举事件、耗时与错误码；不含正文、URL、标题、令牌或邮箱。 */
  async function trackTelemetry(cfg, event, opts) {
    if (!cfg || cfg.telemetryEnabled === false || !ALLOWED_EVENTS.has(event)) return;
    const errorCode = opts && opts.errorCode
      ? String(opts.errorCode).toUpperCase().replace(/[^A-Z0-9_]/g, '').slice(0, 32)
      : undefined;
    const durationMs = opts && Number.isFinite(opts.durationMs)
      ? Math.max(0, Math.min(600000, Math.round(opts.durationMs)))
      : 0;
    try {
      await fetch(String(cfg.baseUrl || 'http://127.0.0.1:8090').replace(/\/+$/, '') + '/api/telemetry/batch', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          anonymousId: await anonymousId(),
          events: [{
            event,
            durationMs,
            errorCode,
            appVersion: chrome.runtime.getManifest().version,
            platform: 'web-clipper',
            planCode: 'CLAUDE_TRIAL',
          }],
        }),
      });
    } catch (_) { /* 遥测失败绝不影响剪藏 */ }
  }

  global.VF = { mcpCall, loadConfig, saveConfig, trackTelemetry };
})(typeof window !== 'undefined' ? window : self);

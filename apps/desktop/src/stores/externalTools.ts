import { ref } from 'vue';
import { ApiClient, ApiError } from '@vaultflow/api-sdk';
import type { AccessTokenCreateResp, AccessTokenView, ExternalToolId, McpEndpointView, TokenScope } from '@vaultflow/shared-types';
import { getApiBaseUrl } from '../apiBase';
import { track } from '../telemetry';

const TOKEN_KEY = 'workbench.token.v1';

const api = new ApiClient({
  baseUrl: () => getApiBaseUrl(),
  getToken: () => localStorage.getItem(TOKEN_KEY),
});

export interface ExternalToolInfo {
  id: ExternalToolId;
  label: string;
  hint: string;
  configPath: string;
  steps: string;
}

/** 已验证支持 MCP / HTTP 工具接入的外部 AI 工具。 */
export const EXTERNAL_TOOLS: ExternalToolInfo[] = [
  {
    id: 'workbuddy', label: 'WorkBuddy', hint: '自定义 MCP 连接器',
    configPath: '~/.workbuddy/mcp.json',
    steps: '在 mcpServers 中粘贴配置，重启 WorkBuddy 后在连接器列表启用 VaultFlow。',
  },
  {
    id: 'doubao', label: '豆包 / 扣子', hint: 'MCP 服务或 HTTP 插件',
    configPath: '扣子空间 → 添加 MCP 服务',
    steps: '填入 MCP URL 与 Bearer 请求头；若只支持 HTTP 插件，改用下方调用模板。',
  },
  {
    id: 'qwen', label: '千问 / Qwen Code', hint: 'MCP 配置或自定义工具',
    configPath: '~/.qwen/settings.json',
    steps: '在 mcpServers 中粘贴配置，重启客户端后在工具列表启用 VaultFlow。',
  },
  {
    id: 'cursor', label: 'Cursor', hint: 'MCP Server · 支持一键 DeepLink',
    configPath: '~/.cursor/mcp.json',
    steps: '点击「一键安装」或粘贴 mcpServers 配置，重启 Cursor 后在 Settings → MCP 查看工具。',
  },
  {
    id: 'claude', label: 'Claude Code / Desktop', hint: 'MCP Server',
    configPath: 'claude_desktop_config.json / ~/.claude.json',
    steps: '粘贴到 mcpServers，或运行 claude mcp add vaultflow --transport http <url> --header "Authorization: Bearer <PAT>"。',
  },
  {
    id: 'custom', label: '自定义客户端', hint: '标准 Streamable HTTP MCP',
    configPath: '客户端 MCP 配置文件',
    steps: '使用 POST /mcp（JSON-RPC 2.0），鉴权头为 Authorization: Bearer <PAT>。',
  },
];

/** 生成对应客户端的 MCP JSON 配置；url 传云端 SSE 地址时自动适配。 */
export function buildMcpConfig(tool: ExternalToolId, url: string, token: string, includeWrite: boolean,
                               useCloudSse = false): string {
  const base = url.replace(/\/$/, '');
  const endpoint = useCloudSse && base.endsWith('/mcp/sse') ? base : `${base}/mcp`;
  const server: Record<string, unknown> = {
    url: endpoint,
    headers: { Authorization: `Bearer ${token}` },
  };
  if (tool === 'doubao') server.type = 'streamable-http';
  if (useCloudSse) server.transport = 'sse';
  if (!includeWrite) server.notes = '该令牌为只读权限';
  return JSON.stringify({ mcpServers: { vaultflow: server } }, null, 2);
}

/** 生成 Cursor / Claude 一键安装 DeepLink。 */
export function buildMcpDeepLink(tool: ExternalToolId, url: string, token: string, includeWrite: boolean): string {
  const config = buildMcpConfig(tool, url, token, includeWrite);
  const bytes = new TextEncoder().encode(config);
  let binary = '';
  for (const b of bytes) binary += String.fromCharCode(b);
  const encoded = btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
  if (tool === 'cursor') return `cursor://anysphere.cursor-deeplink/mcp/install?name=vaultflow&config=${encoded}`;
  if (tool === 'claude') return `claude://mcp/install?name=vaultflow&config=${encoded}`;
  return '';
}

/** 生成 HTTP 插件调用模板（豆包 / 千问无 MCP 握手能力时使用）。 */
export function buildHttpSnippet(url: string, token: string): string {
  const base = url.replace(/\/$/, '');
  return [
    `POST ${base}/api/tools/call`,
    `Authorization: Bearer ${token}`,
    'Content-Type: application/json',
    '',
    JSON.stringify({ name: 'search_notes', arguments: { query: '周报' } }, null, 2),
  ].join('\n');
}

const tokens = ref<AccessTokenView[]>([]);
const client = ref<ExternalToolId>('workbuddy');
const tokenName = ref('');
const writable = ref(false);
const allowKnowledgeAsk = ref(false);
const expiresInDays = ref(30);
const folderScope = ref('');
const createdToken = ref('');
const notice = ref('');
const busy = ref(false);
const endpoint = ref<McpEndpointView | null>(null);
const useCloud = ref(false);

async function loadTokens(): Promise<void> {
  try {
    tokens.value = await api.listTokens();
  } catch (e) {
    notice.value = `令牌列表加载失败：${e instanceof ApiError ? e.message : String(e)}`;
  }
}

async function loadEndpoint(): Promise<void> {
  try {
    endpoint.value = await api.mcpEndpoint();
  } catch { endpoint.value = null; }
}

async function createToken(): Promise<AccessTokenCreateResp | null> {
  const name = tokenName.value.trim() || EXTERNAL_TOOLS.find((t) => t.id === client.value)?.label || '外部 AI';
  busy.value = true;
  notice.value = '';
  try {
    const scopes: TokenScope[] = ['read'];
    if (writable.value) scopes.push('write');
    if (allowKnowledgeAsk.value) scopes.push('knowledge_ask');
    const resp = await api.createToken({
      name,
      client: client.value,
      scopes,
      expiresInDays: Number(expiresInDays.value) || 0,
      folderScope: folderScope.value.trim() || undefined,
    });
    createdToken.value = resp.token;
    tokenName.value = '';
    await loadTokens();
    notice.value = '令牌已创建，明文仅显示一次，请立即复制到外部工具。';
    track('mcp_call');
    return resp;
  } catch (e) {
    track('mcp_call', { errorCode: 'MCP_TOKEN_FAILED' });
    notice.value = `创建失败：${e instanceof ApiError ? e.message : String(e)}`;
    return null;
  } finally {
    busy.value = false;
  }
}

async function revokeToken(id: string): Promise<void> {
  busy.value = true;
  try {
    await api.revokeToken(id);
    createdToken.value = '';
    await loadTokens();
    notice.value = '令牌已撤销，使用该令牌的工具将立即失效。';
  } catch (e) {
    notice.value = `撤销失败：${e instanceof ApiError ? e.message : String(e)}`;
  } finally {
    busy.value = false;
  }
}

async function copyText(text: string, message: string): Promise<void> {
  if (navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(text);
      notice.value = message;
      return;
    } catch { /* 降级展示 */ }
  }
  notice.value = text;
}

function activeBase(): string {
  if (useCloud.value && endpoint.value?.enabled && endpoint.value.sseUrl) return endpoint.value.sseUrl;
  return getApiBaseUrl();
}

export function useExternalTools() {
  return {
    tokens, client, tokenName, writable, allowKnowledgeAsk, expiresInDays, folderScope,
    createdToken, notice, busy, endpoint, useCloud,
    loadTokens, loadEndpoint, createToken, revokeToken, copyText,
    mcpConfig: () => buildMcpConfig(client.value, activeBase(), createdToken.value || '<PAT>',
      writable.value, useCloud.value && Boolean(endpoint.value?.enabled)),
    deepLink: () => buildMcpDeepLink(client.value, activeBase(), createdToken.value || '<PAT>', writable.value),
    httpSnippet: () => buildHttpSnippet(getApiBaseUrl(), createdToken.value || '<PAT>'),
    apiBase: getApiBaseUrl(),
  };
}

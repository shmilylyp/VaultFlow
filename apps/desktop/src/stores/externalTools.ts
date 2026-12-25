import { ref } from 'vue';
import { ApiClient, ApiError } from '@vaultflow/api-sdk';
import type { AccessTokenCreateResp, AccessTokenView, ExternalToolId } from '@vaultflow/shared-types';
import { getApiBaseUrl } from '../apiBase';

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
    id: 'cursor', label: 'Cursor', hint: 'MCP Server',
    configPath: '~/.cursor/mcp.json',
    steps: '粘贴到 mcpServers，重启 Cursor 后在 Settings → MCP 查看工具。',
  },
  {
    id: 'claude', label: 'Claude Desktop', hint: 'MCP Server',
    configPath: 'claude_desktop_config.json',
    steps: '粘贴到 mcpServers，重启 Claude Desktop 即可调用笔记工具。',
  },
  {
    id: 'custom', label: '自定义客户端', hint: '标准 Streamable HTTP MCP',
    configPath: '客户端 MCP 配置文件',
    steps: '使用 POST /mcp（JSON-RPC 2.0），鉴权头为 Authorization: Bearer <PAT>。',
  },
];

/** 生成对应客户端的 MCP 配置片段。 */
export function buildMcpConfig(tool: ExternalToolId, url: string, token: string, includeWrite: boolean): string {
  const serverName = tool === 'workbuddy' ? 'vaultflow' : 'vaultflow';
  return JSON.stringify({
    mcpServers: {
      [serverName]: {
        url: `${url.replace(/\/$/, '')}/mcp`,
        headers: { Authorization: `Bearer ${token}` },
        ...(includeWrite ? {} : { notes: '该令牌为只读权限' }),
      },
    },
  }, null, 2);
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
const createdToken = ref('');
const notice = ref('');
const busy = ref(false);

async function loadTokens(): Promise<void> {
  try {
    tokens.value = await api.listTokens();
  } catch (e) {
    notice.value = `令牌列表加载失败：${e instanceof ApiError ? e.message : String(e)}`;
  }
}

async function createToken(): Promise<AccessTokenCreateResp | null> {
  const name = tokenName.value.trim() || EXTERNAL_TOOLS.find((t) => t.id === client.value)?.label || '外部 AI';
  busy.value = true;
  notice.value = '';
  try {
    const resp = await api.createToken({
      name,
      client: client.value,
      scopes: writable.value ? ['read', 'write'] : ['read'],
    });
    createdToken.value = resp.token;
    tokenName.value = '';
    await loadTokens();
    notice.value = '令牌已创建，明文仅显示一次，请立即复制到外部工具。';
    return resp;
  } catch (e) {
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

export function useExternalTools() {
  return {
    tokens, client, tokenName, writable, createdToken, notice, busy,
    loadTokens, createToken, revokeToken, copyText,
    mcpConfig: () => buildMcpConfig(client.value, getApiBaseUrl(), createdToken.value || '<PAT>', writable.value),
    httpSnippet: () => buildHttpSnippet(getApiBaseUrl(), createdToken.value || '<PAT>'),
    apiBase: getApiBaseUrl(),
  };
}

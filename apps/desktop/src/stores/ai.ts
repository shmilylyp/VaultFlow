import { ref } from 'vue';
import { ApiClient, ApiError } from '@vaultflow/api-sdk';
import type { AiChatScene, AiProviderView, KnowledgeAskResult } from '@vaultflow/shared-types';

/** 桌面端 AI 助手（第 9 周）：场景化流式对话，模型可按 provider 切换。 */
const TOKEN_KEY = 'workbench.token.v1';
const DEFAULT_BASE_URL = 'http://localhost:8080';

const api = new ApiClient({
  baseUrl: DEFAULT_BASE_URL,
  getToken: () => localStorage.getItem(TOKEN_KEY),
});

const input = ref('');
const output = ref('');
const streaming = ref(false);
const error = ref('');
const scene = ref<AiChatScene>('GENERAL');
const providers = ref<AiProviderView[]>([]);
const selectedProviderId = ref('');
/** 第 10 周：知识库问答结果（含来源引用） */
const askResult = ref<KnowledgeAskResult | null>(null);
const asking = ref(false);

async function loadProviders(): Promise<void> {
  try {
    providers.value = (await api.listAiProviders()).filter((item) => item.capability === 'LLM');
  } catch (e) {
    error.value = `模型列表加载失败：${e instanceof ApiError ? e.message : String(e)}`;
  }
}

/** 针对给定文本发起流式对话；onDelta 逐块回调，结束时 output 保留完整文本。 */
async function chat(text: string): Promise<void> {
  const prompt = text.trim();
  if (!prompt || streaming.value) return;
  input.value = prompt;
  output.value = '';
  error.value = '';
  streaming.value = true;
  try {
    await api.aiChatStream({
      prompt,
      scene: scene.value,
      providerId: selectedProviderId.value || undefined,
    }, (delta) => { output.value += delta; });
  } catch (e) {
    error.value = `AI 请求失败：${e instanceof ApiError ? e.message : String(e)}`;
  } finally {
    streaming.value = false;
  }
}

/** 生成 MCP 客户端配置（第 11 周）：用当前 JWT 作为 Bearer Token。 */
function mcpConfig(): string {
  const token = localStorage.getItem(TOKEN_KEY) ?? '';
  return JSON.stringify({
    mcpServers: {
      vaultflow: {
        url: `${DEFAULT_BASE_URL}/mcp`,
        headers: { Authorization: `Bearer ${token}` },
      },
    },
  }, null, 2);
}

/** 基于个人笔记库问答，答案附来源引用（第 10 周）。 */
async function ask(question: string): Promise<void> {
  const q = question.trim();
  if (!q || asking.value) return;
  asking.value = true;
  error.value = '';
  askResult.value = null;
  try {
    askResult.value = await api.askKnowledge(q);
  } catch (e) {
    error.value = `问答失败：${e instanceof ApiError ? e.message : String(e)}`;
  } finally {
    asking.value = false;
  }
}

/** 以当前选中笔记为输入，按场景执行总结/扩写/润色/翻译。 */
function runScene(targetScene: AiChatScene, noteContent: string): Promise<void> {
  scene.value = targetScene;
  return chat(`请处理以下笔记内容：\n\n${noteContent}`);
}

export function useAiStore() {
  return {
    input, output, streaming, error, scene, providers, selectedProviderId,
    askResult, asking,
    loadProviders, chat, ask, runScene, mcpConfig,
  };
}

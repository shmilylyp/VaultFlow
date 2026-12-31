<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { ApiClient, ApiError } from '@vaultflow/api-sdk';
import type { AgentConfig, AiChatScene } from '@vaultflow/shared-types';
import { useAiStore } from '../stores/ai';
import { EXTERNAL_TOOLS, useExternalTools } from '../stores/externalTools';
import { getApiBaseUrl } from '../apiBase';

const emit = defineEmits<{
  (e: 'apply', text: string): void;
  (e: 'open-note', id: string): void;
  (e: 'open-settings', section: 'billing' | 'ai'): void;
}>();

const quotaApi = new ApiClient({
  baseUrl: () => getApiBaseUrl(),
  getToken: () => localStorage.getItem('workbench.token.v1'),
});

/** 引导横幅：未登录或未配置任何 AI 账号时，明确告诉用户下一步怎么做 */
const authed = ref(true);
const needsSetup = computed(() => !authed.value || providers.value.length === 0);
const setupText = computed(() => !authed.value
  ? '未登录：登录后可使用云端 AI 与计费额度，也可配置自己的 AI Key 本地直连。'
  : '尚未配置 AI 账号：在「自定义 AI 账号」里按引导接入自己的 Key 即可开始对话。');

const props = defineProps<{
  noteContent: string;
  noteId: string;
  uiMode?: 'simple' | 'advanced';
}>();

const {
  input, output, streaming, error, scene, providers, selectedProviderId,
  askResult, asking, agents, billing, callLogs, agentBusy,
  loadProviders, chat, ask, runScene,
  loadAgents, loadBilling, loadCallLogs, saveAgent, deleteAgent, changeBillingMode,
  runAutoTag, runWeeklyReport,
} = useAiStore();

const {
  tokens: extTokens, client: extClient, tokenName: extTokenName, writable: extWritable,
  createdToken: extCreatedToken, notice: extNotice, busy: extBusy,
  loadTokens: loadExtTokens, createToken: createExtToken, revokeToken: revokeExtToken,
  copyText: copyExtText, mcpConfig: extMcpConfig, httpSnippet: extHttpSnippet, apiBase: extApiBase,
} = useExternalTools();
const currentTool = () => EXTERNAL_TOOLS.find((t) => t.id === extClient.value) ?? EXTERNAL_TOOLS[0];

function openExternal(): void {
  mode.value = 'external';
  void loadExtTokens();
}

const scenes: Array<{ key: AiChatScene; label: string }> = [
  { key: 'GENERAL', label: '对话' },
  { key: 'SUMMARY', label: '总结' },
  { key: 'EXPAND', label: '扩写' },
  { key: 'POLISH', label: '润色' },
  { key: 'TRANSLATE', label: '翻译' },
];
const localInput = ref('');
const mode = ref<'chat' | 'ask' | 'agent' | 'external'>('chat');

// 第 12 周 Agent 编辑草稿
const agentDraft = ref<AgentConfig>({
  name: '', systemPrompt: '', scene: 'GENERAL', autoTag: false, weeklyReport: false, weeklyCron: '0 0 9 * * MON', enabled: true,
});
const billingModes: Array<'AUTO' | 'BYOK' | 'HOSTED'> = ['AUTO', 'BYOK', 'HOSTED'];

onMounted(() => {
  authed.value = Boolean(localStorage.getItem('workbench.token.v1'));
  void loadProviders();
});

function openAgent(): void {
  mode.value = 'agent';
  void loadAgents();
  void loadBilling();
  void loadCallLogs();
}

function editAgent(config: AgentConfig): void {
  agentDraft.value = { ...config };
}

function submitAgent(): void {
  if (!agentDraft.value.name?.trim()) return;
  void saveAgent({ ...agentDraft.value });
  agentDraft.value = { name: '', systemPrompt: '', scene: 'GENERAL', autoTag: false, weeklyReport: false, weeklyCron: '0 0 9 * * MON', enabled: true };
}

function handleAutoTag(): void {
  void runAutoTag(props.noteId).then((tags) => {
    if (tags.length) error.value = `已自动打标签：${tags.join('、')}`;
  });
}

function send(): void {
  const text = localInput.value.trim();
  if (!text) return;
  localInput.value = '';
  if (mode.value === 'ask') void ask(text);
  else void chat(text);
}

function apply(): void {
  if (output.value) emit('apply', output.value);
}

const quotaExceeded = computed(() => Boolean(error.value)
  && (error.value.includes('加油包') || error.value.includes('额度已用尽') || error.value.includes('额度不足')));

async function switchByok(): Promise<void> {
  try {
    await quotaApi.setBillingMode('BYOK');
    await loadBilling();
    error.value = '已切换为自定义 AI 账号；请在「设置 → 自定义 AI 账号」接入密钥。';
    emit('open-settings', 'ai');
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  }
}
</script>

<template>
  <aside class="ai-panel">
    <div class="ai-head">
      <span class="eyebrow">INTELLIGENCE · 助手</span>
      <select v-model="selectedProviderId" class="ai-model" title="选择模型">
        <option value="">默认模型</option>
        <option v-for="p in providers" :key="p.id" :value="p.id">{{ p.modelName }}</option>
      </select>
    </div>
    <div v-if="needsSetup" class="ai-setup">
      <span class="ai-setup-text">{{ setupText }}</span>
      <button class="ai-setup-btn" @click="emit('open-settings', 'ai')">去配置</button>
    </div>

    <div class="mode-row">
      <button class="mode-btn" :class="{ active: mode === 'chat' }" @click="mode = 'chat'">对话</button>
      <button class="mode-btn" :class="{ active: mode === 'ask' }" @click="mode = 'ask'">知识库</button>
      <template v-if="props.uiMode !== 'simple'">
        <button class="mode-btn" :class="{ active: mode === 'agent' }" @click="openAgent">Agent</button>
        <button class="mode-btn" :class="{ active: mode === 'external' }" @click="openExternal">外部接入</button>
      </template>
    </div>

    <template v-if="mode === 'chat'">
    <div class="scene-row">
      <button
        v-for="item in scenes"
        :key="item.key"
        class="scene-btn"
        :class="{ active: scene === item.key }"
        :disabled="streaming"
        @click="runScene(item.key, props.noteContent)"
      >{{ item.label }}</button>
    </div>
    <p class="scene-hint">场景按钮以当前笔记内容为输入；对话输入框用于自由提问。</p>

    <div class="ai-output" :class="{ empty: !output }">
      {{ output || (streaming ? '生成中…' : '结果将在这里流式显示') }}
    </div>
    </template>

    <template v-else-if="mode === 'ask'">
      <p class="scene-hint">基于整库笔记检索后作答，答案中的 [n] 对应下方来源。</p>
      <div class="ai-output" :class="{ empty: !askResult }">
        {{ askResult ? askResult.answer : (asking ? '检索并生成中…' : '向笔记库提问，例如「我上周记录了哪些待办？」') }}
      </div>
      <div v-if="askResult && askResult.sources.length" class="sources">
        <div
          v-for="(src, i) in askResult.sources"
          :key="src.noteId"
          class="source-item"
          @click="emit('open-note', src.noteId)"
        >
          <span class="source-index">[{{ i + 1 }}]</span>
          <span class="source-title">{{ src.title }}</span>
          <span class="source-excerpt">{{ src.excerpt }}</span>
        </div>
      </div>
    </template>

    <template v-else-if="mode === 'agent'">
      <p class="scene-hint">自定义 Agent 指令可复用于 MCP 与外部 Agent；HOSTED 模式按用量扣减额度。</p>
      <div class="billing-box">
        <div class="billing-row">
          <span>计费模式</span>
          <select :value="billing?.mode || 'AUTO'" class="ai-model" @change="changeBillingMode(($event.target as HTMLSelectElement).value as 'AUTO' | 'BYOK' | 'HOSTED')">
            <option v-for="m in billingModes" :key="m" :value="m">{{ m }}</option>
          </select>
        </div>
        <div class="billing-row">实际轨道：<strong>{{ billing?.effectiveMode || '-' }}</strong></div>
        <div class="billing-row">额度：<strong>{{ billing?.quotaUsed ?? 0 }} / {{ billing?.quotaTotal ?? 0 }}</strong> tokens</div>
        <div class="billing-row">官方托管：{{ billing?.hostedEnabled ? '已启用' : '未启用' }}</div>
      </div>
      <div class="agent-actions">
        <button class="scene-btn" :disabled="agentBusy" @click="runWeeklyReport">生成周报</button>
        <button class="scene-btn" @click="handleAutoTag">自动打标签</button>
      </div>
      <div class="agent-list">
        <div v-for="a in agents" :key="a.id || a.name" class="agent-item" @click="editAgent(a)">
          <span class="agent-name">{{ a.name }}</span>
          <span class="agent-flags">{{ a.autoTag ? '自动标签 ' : '' }}{{ a.weeklyReport ? '周报' : '' }}</span>
          <button class="agent-del" @click.stop="deleteAgent(a.id!)">删</button>
        </div>
        <div v-if="!agents.length" class="agent-empty">暂无自定义 Agent</div>
      </div>
      <div class="agent-form">
        <input v-model="agentDraft.name" class="ai-input" placeholder="Agent 名称" />
        <textarea v-model="agentDraft.systemPrompt" class="ai-input" placeholder="自定义 System Prompt…" />
        <div class="agent-form-row">
          <label><input v-model="agentDraft.autoTag" type="checkbox" />自动打标签</label>
          <label><input v-model="agentDraft.weeklyReport" type="checkbox" />定时周报</label>
        </div>
        <button class="ai-send" :disabled="agentBusy || !agentDraft.name?.trim()" @click="submitAgent">保存 Agent</button>
      </div>
      <div class="log-box">
        <strong>最近调用</strong>
        <div v-for="log in callLogs" :key="log.id" class="log-item">
          <span>{{ log.capability }}</span>
          <span>{{ log.billingMode }}</span>
          <span>{{ log.tokensIn + '+' + log.tokensOut }}</span>
          <span>{{ log.latencyMs }}ms</span>
          <span :class="log.success ? 'log-ok' : 'log-fail'">{{ log.success ? '成功' : '失败' }}</span>
        </div>
        <div v-if="!callLogs.length" class="agent-empty">暂无调用记录</div>
      </div>
    </template>

    <template v-else-if="mode === 'external'">
      <p class="scene-hint">用个人访问令牌（PAT）让 WorkBuddy、豆包、千问等调用 VaultFlow 工具。云端工具需 HTTPS 公网地址，本机仅 localhost 可用。</p>
      <div class="ext-tools">
        <button
          v-for="t in EXTERNAL_TOOLS"
          :key="t.id"
          class="scene-btn"
          :class="{ active: extClient === t.id }"
          @click="extClient = t.id"
        >{{ t.label }}</button>
      </div>
      <div class="ext-card">
        <strong>{{ currentTool().label }} · {{ currentTool().hint }}</strong>
        <span class="ext-path">配置位置：{{ currentTool().configPath }}</span>
        <span class="ext-hint">{{ currentTool().steps }}</span>
        <span class="ext-path">服务地址：{{ extApiBase }}</span>
      </div>
      <div class="ext-form">
        <input v-model="extTokenName" class="ai-input" placeholder="令牌名称，如 我的豆包" />
        <label class="ext-check"><input v-model="extWritable" type="checkbox" />允许写入（新建/速记），默认只读</label>
        <button class="ai-send" :disabled="extBusy" @click="createExtToken">创建访问令牌</button>
      </div>
      <div v-if="extCreatedToken" class="ext-token">
        <strong>新令牌（仅显示一次）</strong>
        <code>{{ extCreatedToken }}</code>
        <button class="scene-btn" @click="copyExtText(extCreatedToken, '令牌已复制到剪贴板')">复制令牌</button>
      </div>
      <div class="ext-card">
        <div class="ext-row"><strong>MCP 配置</strong><button class="scene-btn" @click="copyExtText(extMcpConfig(), 'MCP 配置已复制')">复制</button></div>
        <pre class="ext-code">{{ extMcpConfig() }}</pre>
        <div class="ext-row"><strong>HTTP 插件模板</strong><button class="scene-btn" @click="copyExtText(extHttpSnippet(), 'HTTP 插件模板已复制')">复制</button></div>
        <pre class="ext-code">{{ extHttpSnippet() }}</pre>
      </div>
      <div class="ext-list">
        <strong>已有令牌</strong>
        <div v-for="t in extTokens" :key="t.id" class="ext-item">
          <span>{{ t.name }} · {{ t.client }}</span>
          <code>{{ t.prefix }}…</code>
          <span>{{ t.scopes.join(',') }}</span>
          <button class="agent-del" :disabled="extBusy" @click="revokeExtToken(t.id)">撤销</button>
        </div>
        <div v-if="!extTokens.length" class="agent-empty">尚未创建令牌</div>
      </div>
      <div v-if="extNotice" class="ext-notice">{{ extNotice }}</div>
    </template>

    <div v-if="error" class="ai-error">{{ error }}</div>
    <div v-if="quotaExceeded" class="quota-guide">
      <button class="scene-btn" @click="emit('open-settings', 'billing')">购买 AI 加油包</button>
      <button class="scene-btn" @click="switchByok">接入自己的 AI 账号</button>
    </div>

    <div v-if="mode === 'chat' || mode === 'ask'" class="ai-input-row">
      <textarea
        v-model="localInput"
        class="ai-input"
        :placeholder="mode === 'ask' ? '向笔记库提问…' : '向 AI 提问…'"
        :disabled="streaming || asking"
        @keydown.enter.exact.prevent="send"
      />
      <button class="ai-send" :disabled="streaming || asking || !localInput.trim()" @click="send">发送</button>
      <button v-if="mode === 'chat'" class="ai-apply" :disabled="!output || streaming" @click="apply">应用到笔记</button>
      <button class="ai-apply" @click="openExternal">外部 AI 接入</button>
    </div>
  </aside>
</template>

<style scoped>
.ai-panel { width: 300px; min-width: 300px; display: flex; flex-direction: column; overflow-y: auto; border-left: 1px solid var(--line); background: linear-gradient(180deg, var(--sky-2), var(--sheet-soft)); padding: 16px; box-sizing: border-box; }
.ai-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px; }
.ai-setup { margin: -4px 0 12px; padding: 10px 12px; background: var(--sea-soft, #e8f5f8); border: 1px solid var(--sea, #2b90a3); border-radius: 11px; display: flex; flex-direction: column; gap: 8px; }
.ai-setup-text { font-size: 11px; line-height: 1.65; color: var(--ink-2, #33566a); }
.ai-setup-btn { align-self: flex-start; padding: 5px 14px; border: 0; border-radius: 8px; background: var(--sea, #2b90a3); color: #fff; font-size: 11px; cursor: pointer; }
.ai-setup-btn:hover { filter: brightness(1.06); }
.ai-model { max-width: 152px; height: 28px; padding: 0 7px; border: 1px solid var(--line); border-radius: 8px; font-size: 11px; background: var(--sheet); color: var(--ink-2); }
.mode-row { display: flex; gap: 3px; padding: 3px; margin-bottom: 12px; background: var(--mist); border: 1px solid var(--line); border-radius: 10px; }
.mode-btn {
  flex: 1; padding: 6px 2px; border: 0; background: transparent; border-radius: 7px;
  font-size: 11px; color: var(--ink-3); transition: background .16s ease, color .16s ease;
}
.mode-btn:hover { color: var(--sea-deep); }
.mode-btn.active { background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; font-weight: 600; box-shadow: 0 2px 7px rgba(43, 144, 163, .22); }
.scene-row { display: flex; flex-wrap: wrap; gap: 5px; }
.scene-btn {
  padding: 4px 10px; border: 1px solid var(--line); background: var(--sheet);
  border-radius: 20px; font-size: 11px; color: var(--ink-2); transition: all .15s ease;
}
.scene-btn:hover:not(:disabled) { border-color: var(--sea); color: var(--sea-deep); }
.scene-btn.active { background: var(--sea); border-color: var(--sea); color: #fff; }
.scene-btn:disabled { opacity: .45; }
.scene-hint { margin: 9px 0; font-size: 10.5px; color: var(--ink-3); line-height: 1.6; }
.ai-output {
  flex: 1; min-height: 120px; overflow-y: auto; padding: 12px;
  background: var(--sheet); border: 1px solid var(--line); border-top: 3px solid var(--sky);
  border-radius: 12px; font-size: 12px; line-height: 1.75; white-space: pre-wrap;
  color: var(--ink); box-shadow: var(--shadow-1);
}
.ai-output.empty { color: var(--ink-4); font-style: italic; font-family: var(--font-display); }
.ai-error { margin-top: 8px; padding: 7px 9px; background: #fff4f2; border: 1px solid #f2d5d0; color: #b65445; border-radius: 9px; font-size: 11px; }
.quota-guide { display: flex; gap: 6px; margin-top: 7px; }
.quota-guide .scene-btn { flex: 1; }
.sources { margin-top: 8px; display: flex; flex-direction: column; gap: 5px; max-height: 140px; overflow-y: auto; }
.source-item { padding: 7px 9px; background: var(--sheet); border: 1px solid var(--line); border-radius: 9px; cursor: pointer; font-size: 11px; line-height: 1.5; transition: border-color .15s ease; }
.source-item:hover { border-color: var(--sea); }
.source-index { color: var(--sea); font-family: var(--font-mono); font-weight: 700; margin-right: 5px; }
.source-title { font-weight: 600; color: var(--ink); }
.source-excerpt { display: block; color: var(--ink-3); margin-top: 2px; }
.ai-input-row { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 10px; }
.ai-input { width: 100%; min-height: 58px; padding: 9px; border: 1px solid var(--line); border-radius: 10px; font-size: 12px; resize: vertical; background: var(--sheet); }
.ai-send, .ai-apply { flex: 1; padding: 7px 8px; border-radius: 9px; font-size: 11.5px; transition: all .15s ease; }
.ai-send { border: 0; background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; box-shadow: 0 2px 8px rgba(43, 144, 163, .2); }
.ai-send:hover:not(:disabled) { box-shadow: 0 4px 12px rgba(43, 144, 163, .28); }
.ai-apply { border: 1px solid var(--line-strong); background: var(--sheet); color: var(--ink-2); }
.ai-apply:hover:not(:disabled) { border-color: var(--sea); color: var(--sea-deep); background: var(--sea-soft); }
.ai-send:disabled, .ai-apply:disabled { opacity: .45; }
/* 第 12 周 Agent / 计费 / 日志 */
.billing-box { padding: 10px 12px; background: var(--sheet); border: 1px solid var(--line); border-radius: 11px; font-size: 11px; display: flex; flex-direction: column; gap: 6px; }
.billing-row { display: flex; align-items: center; justify-content: space-between; color: var(--ink-2); }
.billing-row strong { font-family: var(--font-mono); color: var(--sea-deep); }
.agent-actions { display: flex; gap: 6px; margin: 9px 0; }
.agent-actions .scene-btn { flex: 1; text-align: center; }
.agent-list { display: flex; flex-direction: column; gap: 4px; max-height: 100px; overflow-y: auto; }
.agent-item { display: flex; align-items: center; gap: 6px; padding: 6px 8px; background: var(--sheet); border: 1px solid var(--line); border-radius: 9px; font-size: 11px; cursor: pointer; }
.agent-item:hover { border-color: var(--sea); }
.agent-name { flex: 1; font-weight: 600; color: var(--ink); }
.agent-flags { color: var(--ink-3); font-size: 10px; }
.agent-del { border: 0; background: transparent; color: #c96a5b; cursor: pointer; font-size: 11px; }
.agent-empty { font-size: 10px; color: var(--ink-4); padding: 4px; }
.agent-form { display: flex; flex-direction: column; gap: 6px; margin-top: 10px; }
.agent-form .ai-input { min-height: 34px; }
.agent-form-row { display: flex; gap: 14px; font-size: 11px; color: var(--ink-2); }
.log-box { margin-top: 10px; padding: 9px 10px; background: var(--sheet); border: 1px solid var(--line); border-radius: 11px; font-size: 10px; max-height: 110px; overflow-y: auto; }
.log-box strong { font-family: var(--font-mono); font-size: 9px; letter-spacing: .12em; color: var(--ink-3); }
.log-item { display: grid; grid-template-columns: 40px 52px 1fr 50px 34px; gap: 3px; padding-top: 4px; margin-top: 4px; border-top: 1px solid var(--line-soft); font-family: var(--font-mono); color: var(--ink-2); }
.log-ok { color: var(--leaf); }
.log-fail { color: #c96a5b; }
/* 外部 AI 工具接入（PAT + MCP / HTTP 插件） */
.ext-tools { display: flex; flex-wrap: wrap; gap: 5px; }
.ext-card { margin-top: 9px; padding: 9px 10px; background: var(--sheet); border: 1px solid var(--line); border-radius: 11px; display: flex; flex-direction: column; gap: 5px; font-size: 10.5px; color: var(--ink-2); }
.ext-card strong { color: var(--sea-deep); font-size: 11px; }
.ext-path { font-family: var(--font-mono); font-size: 9.5px; color: var(--ink-3); word-break: break-all; }
.ext-hint { line-height: 1.5; }
.ext-form { margin-top: 9px; display: flex; flex-direction: column; gap: 6px; }
.ext-form .ai-input { min-height: 32px; }
.ext-check { display: flex; align-items: center; gap: 6px; font-size: 10.5px; color: var(--ink-2); }
.ext-token { margin-top: 9px; padding: 9px 10px; background: var(--sea-soft); border: 1px solid var(--sea); border-radius: 11px; display: flex; flex-direction: column; gap: 6px; font-size: 10.5px; }
.ext-token strong { color: var(--sea-deep); }
.ext-token code { font-family: var(--font-mono); font-size: 10px; word-break: break-all; color: var(--ink); }
.ext-row { display: flex; align-items: center; justify-content: space-between; }
.ext-code { margin: 0; padding: 7px 8px; background: var(--mist); border-radius: 8px; font-family: var(--font-mono); font-size: 9.5px; line-height: 1.5; white-space: pre-wrap; word-break: break-all; max-height: 130px; overflow-y: auto; color: var(--ink-2); }
.ext-list { margin-top: 9px; display: flex; flex-direction: column; gap: 4px; font-size: 10.5px; }
.ext-list > strong { font-size: 10px; color: var(--ink-3); letter-spacing: .06em; }
.ext-item { display: flex; align-items: center; gap: 5px; padding: 6px 8px; background: var(--sheet); border: 1px solid var(--line); border-radius: 9px; }
.ext-item span:first-child { flex: 1; color: var(--ink); }
.ext-item code { font-family: var(--font-mono); font-size: 9.5px; color: var(--ink-3); }
.ext-item span:nth-child(3) { font-family: var(--font-mono); font-size: 9px; color: var(--sea-deep); }
.ext-notice { margin-top: 8px; padding: 7px 9px; background: var(--sea-soft); border: 1px solid var(--line); color: var(--sea-deep); border-radius: 9px; font-size: 10.5px; line-height: 1.5; }
</style>

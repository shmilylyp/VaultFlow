<script setup lang="ts">
import { onMounted, ref } from 'vue';
import type { AgentConfig, AiChatScene } from '@vaultflow/shared-types';
import { useAiStore } from '../stores/ai';

const emit = defineEmits<{
  (e: 'apply', text: string): void;
  (e: 'open-note', id: string): void;
}>();

const props = defineProps<{
  noteContent: string;
  noteId: string;
}>();

const {
  input, output, streaming, error, scene, providers, selectedProviderId,
  askResult, asking, agents, billing, callLogs, agentBusy,
  loadProviders, chat, ask, runScene, mcpConfig,
  loadAgents, loadBilling, loadCallLogs, saveAgent, deleteAgent, changeBillingMode,
  runAutoTag, runWeeklyReport,
} = useAiStore();

function copyMcpConfig(): void {
  const config = mcpConfig();
  if (navigator.clipboard?.writeText) {
    void navigator.clipboard.writeText(config).then(() => {
      error.value = 'MCP 配置已复制到剪贴板';
    });
  } else {
    error.value = config;
  }
}

const scenes: Array<{ key: AiChatScene; label: string }> = [
  { key: 'GENERAL', label: '对话' },
  { key: 'SUMMARY', label: '总结' },
  { key: 'EXPAND', label: '扩写' },
  { key: 'POLISH', label: '润色' },
  { key: 'TRANSLATE', label: '翻译' },
];
const localInput = ref('');
const mode = ref<'chat' | 'ask' | 'agent'>('chat');

// 第 12 周 Agent 编辑草稿
const agentDraft = ref<AgentConfig>({
  name: '', systemPrompt: '', scene: 'GENERAL', autoTag: false, weeklyReport: false, weeklyCron: '0 0 9 * * MON', enabled: true,
});
const billingModes: Array<'AUTO' | 'BYOK' | 'HOSTED'> = ['AUTO', 'BYOK', 'HOSTED'];

onMounted(() => { void loadProviders(); });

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
</script>

<template>
  <aside class="ai-panel">
    <div class="ai-head">
      <strong>✨ AI 助手</strong>
      <select v-model="selectedProviderId" class="ai-model" title="选择模型">
        <option value="">默认模型</option>
        <option v-for="p in providers" :key="p.id" :value="p.id">{{ p.modelName }}</option>
      </select>
    </div>

    <div class="mode-row">
      <button class="mode-btn" :class="{ active: mode === 'chat' }" @click="mode = 'chat'">对话 / 写作</button>
      <button class="mode-btn" :class="{ active: mode === 'ask' }" @click="mode = 'ask'">知识库问答</button>
      <button class="mode-btn" :class="{ active: mode === 'agent' }" @click="openAgent">Agent/计费</button>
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

    <div v-if="error" class="ai-error">{{ error }}</div>

    <div v-if="mode !== 'agent'" class="ai-input-row">
      <textarea
        v-model="localInput"
        class="ai-input"
        :placeholder="mode === 'ask' ? '向笔记库提问…' : '向 AI 提问…'"
        :disabled="streaming || asking"
        @keydown.enter.exact.prevent="send"
      />
      <button class="ai-send" :disabled="streaming || asking || !localInput.trim()" @click="send">发送</button>
      <button v-if="mode === 'chat'" class="ai-apply" :disabled="!output || streaming" @click="apply">应用到笔记</button>
      <button class="ai-apply" @click="copyMcpConfig">复制 MCP 配置</button>
    </div>
  </aside>
</template>

<style scoped>
.ai-panel { width: 300px; min-width: 300px; display: flex; flex-direction: column; border-left: 1px solid #e5e7eb; background: #fafafa; padding: 12px; box-sizing: border-box; }
.ai-head { display: flex; align-items: center; justify-content: space-between; font-size: 13px; margin-bottom: 10px; }
.ai-model { max-width: 150px; padding: 3px 6px; border: 1px solid #d1d5db; border-radius: 4px; font-size: 11px; background: #fff; }
.mode-row { display: flex; gap: 5px; margin-bottom: 10px; }
.mode-btn { flex: 1; padding: 5px; border: 1px solid #d1d5db; background: #fff; border-radius: 6px; font-size: 11px; cursor: pointer; }
.mode-btn.active { background: #1f2937; color: #fff; border-color: #1f2937; }
.scene-row { display: flex; flex-wrap: wrap; gap: 5px; }
.scene-btn { padding: 3px 10px; border: 1px solid #d1d5db; background: #fff; border-radius: 12px; font-size: 11px; cursor: pointer; }
.scene-btn.active { background: #2563eb; color: #fff; border-color: #2563eb; }
.scene-btn:disabled { opacity: .5; cursor: default; }
.scene-hint { margin: 8px 0; font-size: 10px; color: #9ca3af; line-height: 1.5; }
.ai-output { flex: 1; min-height: 120px; overflow-y: auto; padding: 10px; background: #fff; border: 1px solid #e5e7eb; border-radius: 8px; font-size: 12px; line-height: 1.6; white-space: pre-wrap; }
.ai-output.empty { color: #9ca3af; font-style: italic; }
.ai-error { margin-top: 6px; padding: 6px; background: #fef2f2; color: #dc2626; border-radius: 6px; font-size: 11px; }
.sources { margin-top: 8px; display: flex; flex-direction: column; gap: 5px; max-height: 140px; overflow-y: auto; }
.source-item { padding: 6px 8px; background: #fff; border: 1px solid #e5e7eb; border-radius: 6px; cursor: pointer; font-size: 11px; line-height: 1.5; }
.source-item:hover { border-color: #2563eb; }
.source-index { color: #2563eb; font-weight: 600; margin-right: 4px; }
.source-title { font-weight: 600; }
.source-excerpt { display: block; color: #6b7280; margin-top: 2px; }
.ai-input-row { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 8px; }
.ai-input { width: 100%; min-height: 56px; padding: 8px; box-sizing: border-box; border: 1px solid #d1d5db; border-radius: 6px; font-size: 12px; resize: vertical; }
.ai-send, .ai-apply { flex: 1; padding: 5px; border: 0; border-radius: 6px; font-size: 12px; cursor: pointer; }
.ai-send { background: #2563eb; color: #fff; }
.ai-apply { background: #fff; color: #2563eb; border: 1px solid #2563eb; }
.ai-send:disabled, .ai-apply:disabled { opacity: .5; cursor: default; }
/* 第 12 周 Agent / 计费 / 日志 */
.billing-box { padding: 8px; background: #fff; border: 1px solid #e5e7eb; border-radius: 8px; font-size: 11px; display: flex; flex-direction: column; gap: 5px; }
.billing-row { display: flex; align-items: center; justify-content: space-between; }
.agent-actions { display: flex; gap: 5px; margin: 8px 0; }
.agent-actions .scene-btn { flex: 1; text-align: center; }
.agent-list { display: flex; flex-direction: column; gap: 4px; max-height: 100px; overflow-y: auto; }
.agent-item { display: flex; align-items: center; gap: 6px; padding: 5px 7px; background: #fff; border: 1px solid #e5e7eb; border-radius: 6px; font-size: 11px; cursor: pointer; }
.agent-name { flex: 1; font-weight: 600; }
.agent-flags { color: #6b7280; font-size: 10px; }
.agent-del { border: 0; background: transparent; color: #dc2626; cursor: pointer; font-size: 11px; }
.agent-empty { font-size: 10px; color: #9ca3af; padding: 4px; }
.agent-form { display: flex; flex-direction: column; gap: 5px; margin-top: 8px; }
.agent-form .ai-input { min-height: 34px; }
.agent-form-row { display: flex; gap: 12px; font-size: 11px; color: #374151; }
.log-box { margin-top: 8px; padding: 8px; background: #fff; border: 1px solid #e5e7eb; border-radius: 8px; font-size: 10px; max-height: 110px; overflow-y: auto; }
.log-item { display: grid; grid-template-columns: 40px 52px 1fr 50px 34px; gap: 3px; padding-top: 3px; border-top: 1px solid #f3f4f6; }
.log-ok { color: #059669; }
.log-fail { color: #dc2626; }
</style>

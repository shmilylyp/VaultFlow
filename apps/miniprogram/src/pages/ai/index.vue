<script setup lang="ts">
import { computed, ref } from 'vue';
import { onLoad } from '@dcloudio/uni-app';
import type { AiChatScene, AiProviderView, BillingView, KnowledgeAskResult } from '@vaultflow/shared-types';
import { api } from '../../api/client';
import { useSessionStore } from '../../stores/session';

const { loggedIn } = useSessionStore();

const scenes: Array<{ key: AiChatScene; label: string }> = [
  { key: 'GENERAL', label: '对话' },
  { key: 'SUMMARY', label: '总结' },
  { key: 'EXPAND', label: '扩写' },
  { key: 'POLISH', label: '润色' },
  { key: 'TRANSLATE', label: '翻译' },
];
const mode = ref<'chat' | 'ask'>('chat');
const scene = ref<AiChatScene>('GENERAL');
const input = ref('');
const output = ref('');
const askResult = ref<KnowledgeAskResult | null>(null);
const busy = ref(false);
const error = ref('');
const providers = ref<AiProviderView[]>([]);
const providerIndex = ref(0);
const providerLabels = computed(() => ['默认模型', ...providers.value.map((p) => p.modelName)]);
/** 第 12 周：双轨计费视图 */
const billing = ref<BillingView | null>(null);

onLoad(() => {
  if (!loggedIn.value) return;
  void api.listAiProviders().then((list) => {
    providers.value = list.filter((p) => p.capability === 'LLM');
  }).catch(() => { /* 模型列表失败不阻塞对话 */ });
  void api.billing().then((v) => { billing.value = v; }).catch(() => { /* 计费信息失败不阻塞 */ });
});

function openAuth(): void {
  uni.navigateTo({ url: '/pages/auth/index' });
}

async function submit(): Promise<void> {
  const prompt = input.value.trim();
  if (!prompt || busy.value) return;
  input.value = '';
  output.value = '';
  askResult.value = null;
  error.value = '';
  busy.value = true;
  uni.showLoading({ title: mode.value === 'ask' ? '检索中…' : '生成中…' });
  try {
    if (mode.value === 'ask') {
      askResult.value = await api.askKnowledge(prompt);
    } else {
      const provider = providers.value[providerIndex.value - 1];
      await api.aiChatStream({
        prompt,
        scene: scene.value,
        providerId: provider?.id,
      }, (delta) => { output.value += delta; });
    }
  } catch (e) {
    error.value = `AI 请求失败：${String(e)}`;
  } finally {
    uni.hideLoading();
    busy.value = false;
  }
}

function openSource(noteId: string): void {
  uni.navigateTo({ url: `/pages/notes/detail?id=${encodeURIComponent(noteId)}` });
}

function onProviderChange(event: { detail: { value: number | string } }): void {
  providerIndex.value = Number(event.detail.value) || 0;
}
</script>

<template>
  <view class="page">
    <view v-if="!loggedIn" class="gate">
      <text class="gate-title">请先登录同步账号</text>
      <button class="primary" @click="openAuth">去登录</button>
    </view>

    <view v-else>
      <view class="mode-row">
        <button class="mode-btn" :class="{ active: mode === 'chat' }" @click="mode = 'chat'">对话 / 写作</button>
        <button class="mode-btn" :class="{ active: mode === 'ask' }" @click="mode = 'ask'">知识库问答</button>
      </view>

      <view v-if="mode === 'chat'" class="section">
        <text class="label">场景</text>
        <view class="scene-row">
          <button
            v-for="item in scenes"
            :key="item.key"
            class="scene-btn"
            :class="{ active: scene === item.key }"
            @click="scene = item.key"
          >{{ item.label }}</button>
        </view>
        <text class="label">模型</text>
        <picker mode="selector" :range="providerLabels" :value="providerIndex" @change="onProviderChange">
          <view class="picker">{{ providerLabels[providerIndex] }}</view>
        </picker>
      </view>
      <view v-else class="section">
        <text class="label">基于整库笔记检索作答，答案 [n] 对应下方来源</text>
      </view>

      <view v-if="billing" class="billing-box">
        <text class="billing-line">计费：{{ billing.effectiveMode }} · 额度 {{ billing.quotaUsed }} / {{ billing.quotaTotal }}</text>
      </view>

      <view v-if="error" class="error-tip">{{ error }}</view>

      <view class="ai-output" :class="{ empty: !output && !askResult }">
        <block v-if="askResult">
          <text>{{ askResult.answer }}</text>
          <view class="sources">
            <view
              v-for="(src, i) in askResult.sources"
              :key="src.noteId"
              class="source-item"
              @click="openSource(src.noteId)"
            >
              <text class="source-index">[{{ i + 1 }}]</text>
              <text class="source-title">{{ src.title }}</text>
              <text class="source-excerpt">{{ src.excerpt }}</text>
            </view>
          </view>
        </block>
        <text v-else>{{ output || (busy ? '生成中…' : '输入问题，AI 将生成回答') }}</text>
      </view>

      <view class="input-row">
        <textarea v-model="input" class="ai-input" placeholder="输入问题…" :auto-height="true" />
        <button class="primary" :disabled="busy || !input.trim()" @click="submit">发送</button>
      </view>
    </view>
  </view>
</template>

<style scoped>
.page { padding: 16px; min-height: 100vh; box-sizing: border-box; }
.gate { display: flex; flex-direction: column; align-items: center; gap: 12px; padding-top: 120px; }
.gate-title { font-size: 16px; color: var(--vf-muted); }
.mode-row { display: flex; gap: 8px; margin-bottom: 12px; }
.mode-btn { flex: 1; margin: 0; background: var(--vf-sheet); color: var(--vf-muted); border: 1px solid var(--vf-line); border-radius: 10px; font-size: 12px; }
.mode-btn.active { background: var(--vf-primary-grad); color: #fff; border-color: transparent; box-shadow: 0 3px 10px rgba(43, 144, 163, .2); }
.section { display: flex; flex-direction: column; gap: 8px; margin-bottom: 12px; }
.label { font-size: 12px; color: var(--vf-muted); }
.scene-row { display: flex; flex-wrap: wrap; gap: 6px; }
.scene-btn { padding: 4px 12px; margin: 0; background: var(--vf-sheet); color: var(--vf-text); border: 1px solid var(--vf-line); border-radius: 16px; font-size: 12px; }
.scene-btn.active { background: var(--vf-primary); color: #fff; border-color: transparent; }
.picker { height: 38px; padding: 0 12px; background: var(--vf-sheet); border: 1px solid var(--vf-line); border-radius: 10px; font-size: 13px; line-height: 38px; }
.ai-output {
  min-height: 180px; padding: 12px; margin-bottom: 12px; background: var(--vf-sheet);
  border: 1px solid var(--vf-line-soft); border-top: 3px solid var(--vf-sky);
  border-radius: 12px; font-size: 13px; line-height: 1.7; white-space: pre-wrap; box-shadow: var(--vf-shadow);
}
.ai-output.empty { color: var(--vf-muted); }
.error-tip { padding: 10px; margin-bottom: 10px; color: var(--vf-danger); background: var(--vf-danger-soft); border-radius: 10px; font-size: 12px; }
.billing-box { padding: 8px 10px; margin-bottom: 10px; background: var(--vf-sea-soft); border-radius: 10px; }
.billing-line { font-size: 11px; color: var(--vf-primary-deep); }
.sources { display: flex; flex-direction: column; gap: 6px; margin-top: 10px; }
.source-item { padding: 8px; background: var(--vf-soft); border: 1px solid var(--vf-line-soft); border-radius: 8px; }
.source-index { color: var(--vf-primary); font-weight: 600; margin-right: 4px; }
.source-title { font-weight: 600; color: var(--vf-text); }
.source-excerpt { display: block; color: var(--vf-muted); font-size: 11px; margin-top: 2px; }
.input-row { display: flex; flex-direction: column; gap: 8px; }
.ai-input { width: 100%; min-height: 70px; padding: 10px; box-sizing: border-box; background: var(--vf-sheet); border: 1px solid var(--vf-line); border-radius: 10px; font-size: 14px; }
.primary { background: var(--vf-primary-grad); color: #fff; border-radius: 10px; font-size: 14px; box-shadow: 0 3px 10px rgba(43, 144, 163, .2); }
</style>

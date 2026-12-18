<script setup lang="ts">
import { computed, ref } from 'vue';
import { onLoad } from '@dcloudio/uni-app';
import type { AiChatScene, AiProviderView } from '@vaultflow/shared-types';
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
const scene = ref<AiChatScene>('GENERAL');
const input = ref('');
const output = ref('');
const busy = ref(false);
const error = ref('');
const providers = ref<AiProviderView[]>([]);
const providerIndex = ref(0);
const providerLabels = computed(() => ['默认模型', ...providers.value.map((p) => p.modelName)]);

onLoad(() => {
  if (!loggedIn.value) return;
  void api.listAiProviders().then((list) => {
    providers.value = list.filter((p) => p.capability === 'LLM');
  }).catch(() => { /* 模型列表失败不阻塞对话 */ });
});

function openAuth(): void {
  uni.navigateTo({ url: '/pages/auth/index' });
}

async function ask(): Promise<void> {
  const prompt = input.value.trim();
  if (!prompt || busy.value) return;
  input.value = '';
  output.value = '';
  error.value = '';
  busy.value = true;
  uni.showLoading({ title: '生成中…' });
  try {
    const provider = providers.value[providerIndex.value - 1];
    await api.aiChatStream({
      prompt,
      scene: scene.value,
      providerId: provider?.id,
    }, (delta) => { output.value += delta; });
  } catch (e) {
    error.value = `AI 请求失败：${String(e)}`;
  } finally {
    uni.hideLoading();
    busy.value = false;
  }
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
      <view class="section">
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

      <view v-if="error" class="error-tip">{{ error }}</view>

      <view class="ai-output" :class="{ empty: !output }">
        {{ output || (busy ? '生成中…' : '输入问题，AI 将流式生成回答') }}
      </view>

      <view class="input-row">
        <textarea v-model="input" class="ai-input" placeholder="向 AI 提问…" :auto-height="true" />
        <button class="primary" :disabled="busy || !input.trim()" @click="ask">发送</button>
      </view>
    </view>
  </view>
</template>

<style scoped>
.page { padding: 16px; min-height: 100vh; box-sizing: border-box; }
.gate { display: flex; flex-direction: column; align-items: center; gap: 12px; padding-top: 120px; }
.gate-title { font-size: 16px; }
.section { display: flex; flex-direction: column; gap: 8px; margin-bottom: 12px; }
.label { font-size: 12px; color: var(--vf-muted); }
.scene-row { display: flex; flex-wrap: wrap; gap: 6px; }
.scene-btn { padding: 4px 12px; margin: 0; background: #fff; color: var(--vf-text); border-radius: 14px; font-size: 12px; }
.scene-btn.active { background: var(--vf-primary); color: #fff; }
.picker { height: 38px; padding: 0 12px; background: #fff; border-radius: 8px; font-size: 13px; line-height: 38px; }
.ai-output { min-height: 200px; padding: 12px; margin-bottom: 12px; background: #fff; border-radius: 10px; font-size: 13px; line-height: 1.7; white-space: pre-wrap; }
.ai-output.empty { color: var(--vf-muted); }
.error-tip { padding: 10px; margin-bottom: 10px; color: #dc2626; background: #fef2f2; border-radius: 8px; font-size: 12px; }
.input-row { display: flex; flex-direction: column; gap: 8px; }
.ai-input { width: 100%; min-height: 70px; padding: 10px; box-sizing: border-box; background: #fff; border-radius: 8px; font-size: 14px; }
.primary { background: var(--vf-primary); color: #fff; border-radius: 8px; font-size: 14px; }
</style>

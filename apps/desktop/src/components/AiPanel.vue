<script setup lang="ts">
import { onMounted, ref } from 'vue';
import type { AiChatScene } from '@vaultflow/shared-types';
import { useAiStore } from '../stores/ai';

const emit = defineEmits<{
  (e: 'apply', text: string): void;
}>();

const props = defineProps<{
  noteContent: string;
}>();

const {
  input, output, streaming, error, scene, providers, selectedProviderId,
  loadProviders, chat, runScene,
} = useAiStore();

const scenes: Array<{ key: AiChatScene; label: string }> = [
  { key: 'GENERAL', label: '对话' },
  { key: 'SUMMARY', label: '总结' },
  { key: 'EXPAND', label: '扩写' },
  { key: 'POLISH', label: '润色' },
  { key: 'TRANSLATE', label: '翻译' },
];
const localInput = ref('');

onMounted(() => { void loadProviders(); });

function send(): void {
  const text = localInput.value.trim();
  if (!text) return;
  localInput.value = '';
  void chat(text);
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
    <div v-if="error" class="ai-error">{{ error }}</div>

    <div class="ai-input-row">
      <textarea
        v-model="localInput"
        class="ai-input"
        placeholder="向 AI 提问…"
        :disabled="streaming"
        @keydown.enter.exact.prevent="send"
      />
      <button class="ai-send" :disabled="streaming || !localInput.trim()" @click="send">发送</button>
      <button class="ai-apply" :disabled="!output || streaming" @click="apply">应用到笔记</button>
    </div>
  </aside>
</template>

<style scoped>
.ai-panel { width: 300px; min-width: 300px; display: flex; flex-direction: column; border-left: 1px solid #e5e7eb; background: #fafafa; padding: 12px; box-sizing: border-box; }
.ai-head { display: flex; align-items: center; justify-content: space-between; font-size: 13px; margin-bottom: 10px; }
.ai-model { max-width: 150px; padding: 3px 6px; border: 1px solid #d1d5db; border-radius: 4px; font-size: 11px; background: #fff; }
.scene-row { display: flex; flex-wrap: wrap; gap: 5px; }
.scene-btn { padding: 3px 10px; border: 1px solid #d1d5db; background: #fff; border-radius: 12px; font-size: 11px; cursor: pointer; }
.scene-btn.active { background: #2563eb; color: #fff; border-color: #2563eb; }
.scene-btn:disabled { opacity: .5; cursor: default; }
.scene-hint { margin: 8px 0; font-size: 10px; color: #9ca3af; line-height: 1.5; }
.ai-output { flex: 1; min-height: 120px; overflow-y: auto; padding: 10px; background: #fff; border: 1px solid #e5e7eb; border-radius: 8px; font-size: 12px; line-height: 1.6; white-space: pre-wrap; }
.ai-output.empty { color: #9ca3af; font-style: italic; }
.ai-error { margin-top: 6px; padding: 6px; background: #fef2f2; color: #dc2626; border-radius: 6px; font-size: 11px; }
.ai-input-row { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 8px; }
.ai-input { width: 100%; min-height: 56px; padding: 8px; box-sizing: border-box; border: 1px solid #d1d5db; border-radius: 6px; font-size: 12px; resize: vertical; }
.ai-send, .ai-apply { flex: 1; padding: 5px; border: 0; border-radius: 6px; font-size: 12px; cursor: pointer; }
.ai-send { background: #2563eb; color: #fff; }
.ai-apply { background: #fff; color: #2563eb; border: 1px solid #2563eb; }
.ai-send:disabled, .ai-apply:disabled { opacity: .5; cursor: default; }
</style>

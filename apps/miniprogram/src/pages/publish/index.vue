<script setup lang="ts">
import { computed, ref } from 'vue';
import { onLoad } from '@dcloudio/uni-app';
import { PLATFORM_LABELS, renderForPlatform } from '@vaultflow/markdown-core';
import type { TargetPlatform } from '@vaultflow/markdown-core';
import type { Note } from '@vaultflow/shared-types';
import { api } from '../../api/client';

const platforms = Object.keys(PLATFORM_LABELS) as TargetPlatform[];
const platform = ref<TargetPlatform>('wechat');
const note = ref<Note | null>(null);
const title = ref('');
const busy = ref(false);
const error = ref('');

const html = computed(() => renderForPlatform(note.value?.contentMd || '', { platform: platform.value }));

onLoad((options) => {
  const id = String(options?.noteId || options?.id || '');
  if (!id) { error.value = '缺少笔记参数'; return; }
  void api.getNote(id).then((n) => {
    note.value = n;
    title.value = n.title;
  }).catch((e) => { error.value = String(e); });
});

async function pushDraft(): Promise<void> {
  if (!note.value || busy.value) return;
  busy.value = true;
  try {
    await api.saveDraft({
      noteId: note.value.id,
      platform: platform.value,
      title: title.value,
      markdown: note.value.contentMd,
      html: html.value,
    });
    uni.showToast({ title: '草稿已推送', icon: 'success' });
  } catch (e) {
    error.value = String(e);
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <view class="page">
    <view v-if="!note" class="gate">{{ error || '加载中…' }}</view>
    <view v-else>
      <view class="tabs">
        <button
          v-for="p in platforms"
          :key="p"
          class="tab"
          :class="{ active: platform === p }"
          @click="platform = p"
        >{{ PLATFORM_LABELS[p] }}</button>
      </view>
      <input v-model="title" class="title-input" placeholder="草稿标题" />
      <view class="preview"><rich-text :nodes="html" /></view>
      <button class="primary" :disabled="busy" @click="pushDraft">推送草稿</button>
      <view v-if="error" class="error-tip">{{ error }}</view>
    </view>
  </view>
</template>

<style scoped>
.page { padding: 12px; min-height: 100vh; box-sizing: border-box; }
.gate { padding-top: 100px; text-align: center; color: var(--vf-muted); font-size: 14px; }
.tabs { display: flex; gap: 4px; padding: 3px; margin-bottom: 10px; background: var(--vf-sea-soft); border-radius: 10px; }
.tab { flex: 1; margin: 0; padding: 5px 0; font-size: 10px; background: transparent; color: var(--vf-muted); border-radius: 7px; }
.tab.active { background: var(--vf-primary-grad); color: #fff; box-shadow: 0 2px 8px rgba(43, 144, 163, .22); }
.title-input { width: 100%; box-sizing: border-box; padding: 8px 10px; background: var(--vf-sheet); border: 1px solid var(--vf-line); border-radius: 10px; font-size: 13px; margin-bottom: 10px; }
.preview { padding: 14px; background: var(--vf-sheet); border: 1px solid var(--vf-line-soft); border-top: 3px solid var(--vf-sky); border-radius: 12px; min-height: 240px; margin-bottom: 12px; font-size: 13px; box-shadow: var(--vf-shadow); }
.primary { background: var(--vf-primary-grad); color: #fff; font-size: 13px; border-radius: 10px; box-shadow: 0 3px 10px rgba(43, 144, 163, .2); }
.error-tip { color: var(--vf-danger); background: var(--vf-danger-soft); padding: 8px 10px; border-radius: 8px; font-size: 12px; margin-top: 8px; }
</style>

<script setup lang="ts">
import { ref } from 'vue';
import { onLoad } from '@dcloudio/uni-app';
import type { Note } from '@vaultflow/shared-types';
import { api } from '../../api/client';

const note = ref<Note | null>(null);
const loading = ref(true);
const error = ref('');

function openPublish(): void {
  if (!note.value) return;
  uni.navigateTo({ url: `/pages/publish/index?noteId=${encodeURIComponent(note.value.id)}` });
}

onLoad(async (options) => {
  const id = options?.id as string | undefined;
  if (!id) {
    error.value = '缺少笔记 ID';
    loading.value = false;
    return;
  }
  try {
    note.value = await api.getNote(id);
  } catch (e) {
    error.value = `加载失败：${String(e)}`;
  } finally {
    loading.value = false;
  }
});
</script>

<template>
  <view class="page">
    <view v-if="loading" class="empty">加载中…</view>
    <view v-else-if="error" class="empty error">{{ error }}</view>
    <view v-else-if="note" class="article">
      <text class="title">{{ note.title }}</text>
      <view class="meta">
        <text v-for="tag in note.tags" :key="tag" class="tag">#{{ tag }}</text>
        <text class="time">更新于 {{ note.updatedAt.slice(0, 16).replace('T', ' ') }}</text>
      </view>
      <!-- 轻量阅读：Markdown 源文本按段落渲染，保持阅读流畅 -->
      <view class="body">
        <text v-for="(line, index) in note.contentMd.split('\n')" :key="index" class="line">{{ line || ' ' }}</text>
      </view>
      <button class="publish-btn" @click="openPublish">多平台排版</button>
    </view>
  </view>
</template>

<style scoped>
.page { padding: 16px; min-height: 100vh; box-sizing: border-box; }
.article {
  padding: 18px; background: var(--vf-sheet); border: 1px solid var(--vf-line-soft);
  border-top: 3px solid var(--vf-sky); border-radius: 14px; box-shadow: var(--vf-shadow);
}
.title { display: block; font-size: 20px; font-weight: 700; color: var(--vf-text); margin-bottom: 10px; }
.meta { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 16px; }
.tag { font-size: 12px; color: var(--vf-primary-deep); background: var(--vf-sea-soft); border-radius: 12px; padding: 1px 9px; }
.time { margin-left: auto; font-size: 11px; color: var(--vf-muted); }
.body { display: flex; flex-direction: column; }
.line { font-size: 14px; line-height: 1.9; color: var(--vf-text); word-break: break-all; }
.empty { padding: 60px 0; text-align: center; color: var(--vf-muted); }
.empty.error { color: var(--vf-danger); }
.publish-btn { margin-top: 14px; background: var(--vf-primary-grad); color: #fff; font-size: 13px; border-radius: 10px; }
</style>

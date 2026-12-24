<script setup lang="ts">
import { computed, ref } from 'vue';
import { onLoad, onShareAppMessage } from '@dcloudio/uni-app';
import { renderBasic } from '@vaultflow/markdown-core';
import type { ShareComment, SharedNoteView } from '@vaultflow/shared-types';
import { api } from '../../api/client';

const shareId = ref('');
const password = ref('');
const note = ref<SharedNoteView | null>(null);
const comments = ref<ShareComment[]>([]);
const content = ref('');
const replyTo = ref<string | null>(null);
const error = ref('');
const busy = ref(false);

const html = computed(() => note.value ? renderBasic(note.value.contentMd || '') : '');
const roots = computed(() => comments.value.filter((c) => !c.parentId));
const children = (id: string) => comments.value.filter((c) => c.parentId === id);

onLoad((options) => {
  shareId.value = String(options?.id || options?.shareId || '');
  password.value = String(options?.pwd || '');
  if (shareId.value) {
    void load();
    void loadComments();
  } else {
    error.value = '无效分享链接';
  }
});

onShareAppMessage(() => ({
  title: note.value?.title || 'VaultFlow 分享笔记',
  path: `/pages/share/detail?id=${shareId.value}${password.value ? '&pwd=' + encodeURIComponent(password.value) : ''}`,
}));

async function load(): Promise<void> {
  try {
    note.value = await api.viewShare(shareId.value, password.value || undefined);
  } catch (e) {
    error.value = String(e);
  }
}

async function loadComments(): Promise<void> {
  try {
    comments.value = await api.listComments(shareId.value);
  } catch { /* 评论加载失败不阻塞阅读 */ }
}

async function submit(): Promise<void> {
  const text = content.value.trim();
  if (!text || busy.value) return;
  busy.value = true;
  try {
    await api.postComment(shareId.value, text, replyTo.value || undefined);
    content.value = '';
    replyTo.value = null;
    await loadComments();
  } catch (e) {
    error.value = String(e);
  } finally {
    busy.value = false;
  }
}

function reply(id: string): void {
  replyTo.value = id;
  content.value = '';
}
</script>

<template>
  <view class="page">
    <view v-if="!note" class="gate">
      <text class="gate-title">{{ error || '加载中…' }}</text>
    </view>
    <view v-else>
      <view class="article">
        <text class="title">{{ note.title }}</text>
        <rich-text :nodes="html" />
      </view>
      <view class="comment-box">
        <text class="section-title">评论</text>
        <textarea v-model="content" class="input" placeholder="写下你的评论…" :auto-height="true" />
        <text v-if="replyTo" class="reply-hint">正在回复评论</text>
        <button class="primary" :disabled="busy || !content.trim()" @click="submit">提交</button>
        <view v-if="error" class="error-tip">{{ error }}</view>
        <view v-for="c in roots" :key="c.id" class="comment">
          <text class="author">{{ c.author }}</text>
          <text class="text">{{ c.content }}</text>
          <button class="reply-btn" @click="reply(c.id)">回复</button>
          <view v-for="child in children(c.id)" :key="child.id" class="comment child">
            <text class="author">{{ child.author }}</text>
            <text class="text">{{ child.content }}</text>
          </view>
        </view>
      </view>
    </view>
  </view>
</template>

<style scoped>
.page { padding: 14px; min-height: 100vh; box-sizing: border-box; }
.gate { padding-top: 100px; text-align: center; }
.gate-title { font-size: 15px; color: var(--vf-muted); }
.article {
  padding: 16px; background: var(--vf-sheet); border: 1px solid var(--vf-line-soft);
  border-top: 3px solid var(--vf-sky); border-radius: 12px; margin-bottom: 12px; box-shadow: var(--vf-shadow);
}
.title { display: block; font-size: 20px; font-weight: 700; color: var(--vf-text); margin-bottom: 12px; }
.comment-box { padding: 16px; background: var(--vf-sheet); border: 1px solid var(--vf-line-soft); border-radius: 12px; box-shadow: var(--vf-shadow); }
.section-title { display: block; font-weight: 600; color: var(--vf-text); margin-bottom: 8px; }
.input { width: 100%; box-sizing: border-box; padding: 8px; border: 1px solid var(--vf-line); border-radius: 10px; min-height: 60px; font-size: 13px; background: var(--vf-soft); }
.reply-hint { display: block; font-size: 11px; color: var(--vf-primary-deep); margin: 4px 0; }
.primary { margin: 8px 0; background: var(--vf-primary-grad); color: #fff; font-size: 13px; border-radius: 10px; }
.comment { padding: 10px 0; border-top: 1px solid var(--vf-line-soft); font-size: 13px; }
.comment.child { margin-left: 20px; }
.author { display: block; font-weight: 600; color: var(--vf-primary-deep); font-size: 12px; }
.text { display: block; margin-top: 2px; }
.reply-btn { float: right; padding: 2px 8px; margin: 0; font-size: 11px; background: var(--vf-sea-soft); color: var(--vf-primary-deep); border-radius: 8px; }
.error-tip { color: var(--vf-danger); background: var(--vf-danger-soft); padding: 8px 10px; border-radius: 8px; font-size: 12px; }
</style>

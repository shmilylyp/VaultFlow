<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { ApiClient } from '@vaultflow/api-sdk';
import { PLATFORM_LABELS, renderForPlatform, toPlainText } from '@vaultflow/markdown-core';
import type { TargetPlatform } from '@vaultflow/markdown-core';
import type { PublishDraft } from '@vaultflow/shared-types';

const props = defineProps<{ noteId: string; title: string; content: string }>();

const api = new ApiClient({
  baseUrl: 'http://localhost:8080',
  getToken: () => localStorage.getItem('workbench.token.v1'),
});

const platforms = Object.keys(PLATFORM_LABELS) as TargetPlatform[];
const platform = ref<TargetPlatform>('wechat');
const html = computed(() => renderForPlatform(props.content, { platform: platform.value }));
const draftTitle = ref('');
const drafts = ref<PublishDraft[]>([]);
const notice = ref('');
const busy = ref(false);

watch(() => props.title, (t) => { if (!draftTitle.value) draftTitle.value = t; }, { immediate: true });

onMounted(() => { void loadDrafts(); });

async function loadDrafts(): Promise<void> {
  try { drafts.value = await api.listDrafts(); } catch { /* 未登录不阻塞 */ }
}

async function copyHtml(): Promise<void> {
  try {
    await navigator.clipboard.writeText(html.value);
    notice.value = `${PLATFORM_LABELS[platform.value]} 排版已复制，可直接粘贴到编辑器`;
  } catch {
    notice.value = '复制失败，请手动选中预览内容';
  }
}

async function pushDraft(): Promise<void> {
  if (busy.value) return;
  busy.value = true;
  try {
    await api.saveDraft({
      noteId: props.noteId,
      platform: platform.value,
      title: draftTitle.value || props.title,
      markdown: props.content,
      html: html.value,
    });
    notice.value = '草稿已推送到服务端草稿箱';
    await loadDrafts();
  } catch (e) {
    notice.value = `推送失败：${String(e)}`;
  } finally {
    busy.value = false;
  }
}

async function removeDraft(id: string): Promise<void> {
  await api.deleteDraft(id);
  await loadDrafts();
}

function summary(markdown: string): string {
  return toPlainText(markdown, 40);
}
</script>

<template>
  <aside class="publish-panel">
    <div class="publish-head"><strong>🚀 多平台发布</strong></div>
    <div class="platform-tabs">
      <button
        v-for="p in platforms"
        :key="p"
        class="platform-btn"
        :class="{ active: platform === p }"
        @click="platform = p"
      >{{ PLATFORM_LABELS[p] }}</button>
    </div>
    <input v-model="draftTitle" class="publish-title" placeholder="草稿标题" />
    <div class="preview" v-html="html" />
    <div class="publish-actions">
      <button class="primary-btn" @click="copyHtml">一键复制排版</button>
      <button class="secondary-btn" :disabled="busy" @click="pushDraft">推送草稿</button>
    </div>
    <div v-if="notice" class="notice-line">{{ notice }}</div>
    <div class="draft-list">
      <strong>草稿箱</strong>
      <div v-for="d in drafts" :key="d.id" class="draft-item">
        <span class="draft-platform">{{ PLATFORM_LABELS[d.platform] }}</span>
        <span class="draft-title">{{ d.title }} · {{ summary(d.markdown) }}</span>
        <button class="mini-btn" @click="removeDraft(d.id)">删</button>
      </div>
      <div v-if="!drafts.length" class="draft-empty">暂无草稿</div>
    </div>
  </aside>
</template>

<style scoped>
.publish-panel { width: 320px; min-width: 320px; display: flex; flex-direction: column; border-left: 1px solid #e5e7eb; background: #fafafa; padding: 12px; box-sizing: border-box; }
.publish-head { font-size: 13px; margin-bottom: 10px; }
.platform-tabs { display: flex; gap: 4px; margin-bottom: 8px; }
.platform-btn { flex: 1; padding: 4px 2px; border: 1px solid #d1d5db; background: #fff; border-radius: 5px; font-size: 10px; cursor: pointer; }
.platform-btn.active { background: #1f2937; color: #fff; border-color: #1f2937; }
.publish-title { width: 100%; padding: 6px 8px; box-sizing: border-box; border: 1px solid #d1d5db; border-radius: 6px; font-size: 12px; margin-bottom: 8px; }
.preview { flex: 1; min-height: 160px; overflow-y: auto; background: #fff; border: 1px solid #e5e7eb; border-radius: 8px; padding: 12px; font-size: 12px; }
.publish-actions { display: flex; gap: 6px; margin-top: 8px; }
.primary-btn, .secondary-btn { flex: 1; padding: 6px; border: 0; border-radius: 6px; font-size: 12px; cursor: pointer; }
.primary-btn { background: #2563eb; color: #fff; }
.secondary-btn { background: #fff; color: #2563eb; border: 1px solid #2563eb; }
.secondary-btn:disabled { opacity: .5; }
.notice-line { margin-top: 6px; font-size: 10px; color: #059669; }
.draft-list { margin-top: 10px; font-size: 11px; display: flex; flex-direction: column; gap: 4px; }
.draft-item { display: flex; align-items: center; gap: 6px; padding: 4px 6px; background: #fff; border: 1px solid #e5e7eb; border-radius: 5px; }
.draft-platform { color: #2563eb; white-space: nowrap; }
.draft-title { flex: 1; color: #6b7280; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.draft-empty { color: #9ca3af; font-size: 10px; }
.mini-btn { border: 0; background: transparent; color: #dc2626; cursor: pointer; font-size: 11px; }
</style>

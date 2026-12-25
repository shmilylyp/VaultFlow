<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { ApiClient } from '@vaultflow/api-sdk';
import { PLATFORM_LABELS, renderForPlatform, toPlainText } from '@vaultflow/markdown-core';
import type { TargetPlatform } from '@vaultflow/markdown-core';
import type { PublishDraft } from '@vaultflow/shared-types';
import { getApiBaseUrl } from '../apiBase';

const props = defineProps<{ noteId: string; title: string; content: string }>();

const api = new ApiClient({
  baseUrl: () => getApiBaseUrl(),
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
    <div class="publish-head"><span class="eyebrow">PUBLISH · 多平台排版</span></div>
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
.publish-panel { width: 320px; min-width: 320px; display: flex; flex-direction: column; border-left: 1px solid var(--line); background: linear-gradient(180deg, var(--sky-2), var(--sheet-soft)); padding: 16px; box-sizing: border-box; }
.publish-head { margin-bottom: 12px; }
.platform-tabs { display: flex; gap: 3px; padding: 3px; margin-bottom: 10px; background: var(--mist); border: 1px solid var(--line); border-radius: 10px; }
.platform-btn {
  flex: 1; padding: 6px 2px; border: 0; background: transparent; border-radius: 7px;
  font-size: 10.5px; color: var(--ink-3); transition: background .16s ease, color .16s ease;
}
.platform-btn:hover { color: var(--sea-deep); }
.platform-btn.active { background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; font-weight: 600; box-shadow: 0 2px 7px rgba(43, 144, 163, .22); }
.publish-title { width: 100%; padding: 8px 10px; border: 1px solid var(--line); border-radius: 10px; font-size: 12px; margin-bottom: 10px; background: var(--sheet); font-family: var(--font-display); }
.preview { flex: 1; min-height: 160px; overflow-y: auto; background: var(--sheet); border: 1px solid var(--line); border-top: 3px solid var(--sky); border-radius: 12px; padding: 14px; font-size: 12px; box-shadow: var(--shadow-1); }
.publish-actions { display: flex; gap: 7px; margin-top: 10px; }
.primary-btn, .secondary-btn { flex: 1; padding: 7px; border-radius: 9px; font-size: 11.5px; transition: all .15s ease; }
.primary-btn { border: 0; background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; box-shadow: 0 2px 8px rgba(43, 144, 163, .2); }
.primary-btn:hover { box-shadow: 0 4px 12px rgba(43, 144, 163, .28); }
.secondary-btn { background: var(--sheet); color: var(--ink-2); border: 1px solid var(--line-strong); }
.secondary-btn:hover:not(:disabled) { border-color: var(--sea); color: var(--sea-deep); background: var(--sea-soft); }
.secondary-btn:disabled { opacity: .45; }
.notice-line { margin-top: 8px; font-size: 10.5px; color: var(--leaf-deep); }
.draft-list { margin-top: 14px; padding-top: 12px; border-top: 1px solid var(--line); font-size: 11px; display: flex; flex-direction: column; gap: 5px; }
.draft-list > strong { font-family: var(--font-mono); font-size: 9px; letter-spacing: .14em; color: var(--ink-3); text-transform: uppercase; }
.draft-item { display: flex; align-items: center; gap: 6px; padding: 6px 8px; background: var(--sheet); border: 1px solid var(--line); border-radius: 9px; }
.draft-platform { color: var(--sea-deep); background: var(--sea-soft); padding: 1px 7px; border-radius: 10px; font-size: 10px; white-space: nowrap; }
.draft-title { flex: 1; color: var(--ink-2); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.draft-empty { color: var(--ink-4); font-size: 10.5px; padding: 4px 2px; }
.mini-btn { border: 0; background: transparent; color: #c96a5b; cursor: pointer; font-size: 11px; }
.mini-btn:hover { text-decoration: underline; }
</style>

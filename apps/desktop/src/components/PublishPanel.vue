<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { ApiClient } from '@vaultflow/api-sdk';
import { PLATFORM_LABELS, renderForPlatform, toPlainText } from '@vaultflow/markdown-core';
import type { TargetPlatform } from '@vaultflow/markdown-core';
import type { PublishCheckItem, PublishDraft, PublishPlatformGuide } from '@vaultflow/shared-types';
import { getApiBaseUrl } from '../apiBase';
import { track } from '../telemetry';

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
const guides = ref<PublishPlatformGuide[]>([]);
const checks = ref<PublishCheckItem[]>([]);
const notice = ref('');
const noticeError = ref(false);
const busy = ref(false);
let checkTimer: ReturnType<typeof setTimeout> | null = null;

const currentGuide = computed(() => guides.value.find((g) => g.platform === platform.value));
const blockingChecks = computed(() => checks.value.filter((c) => !c.passed));

watch(() => props.title, (t) => { if (!draftTitle.value) draftTitle.value = t; }, { immediate: true });
watch([platform, draftTitle, () => props.content], () => {
  if (checkTimer) clearTimeout(checkTimer);
  checkTimer = setTimeout(() => { void runCheck(); }, 350);
});

onMounted(() => {
  void loadDrafts();
  void loadWorkflow();
  void runCheck();
});

async function loadWorkflow(): Promise<void> {
  try { guides.value = (await api.publishWorkflow()).guides; } catch { /* 未登录不阻塞 */ }
}

async function runCheck(): Promise<void> {
  try {
    checks.value = await api.publishCheck(draftTitle.value || props.title, props.content, platform.value);
  } catch { checks.value = []; }
}

async function loadDrafts(): Promise<void> {
  try { drafts.value = await api.listDrafts(); } catch { /* 未登录不阻塞 */ }
}

function showNotice(text: string, isError = false): void {
  notice.value = text;
  noticeError.value = isError;
}

async function copyHtml(): Promise<void> {
  try {
    await navigator.clipboard.writeText(html.value);
    showNotice(`${PLATFORM_LABELS[platform.value]} 排版已复制，直接粘贴到对应平台草稿箱`);
  } catch {
    showNotice('复制失败，请手动选中预览内容', true);
  }
}

async function pushDraft(target: TargetPlatform = platform.value): Promise<boolean> {
  const started = Date.now();
  try {
    await api.saveDraft({
      noteId: props.noteId,
      platform: target,
      title: draftTitle.value || props.title,
      markdown: props.content,
      html: renderForPlatform(props.content, { platform: target }),
    });
    track('publish_result', { durationMs: Date.now() - started });
    return true;
  } catch (e) {
    track('publish_result', { durationMs: Date.now() - started, errorCode: 'PUBLISH_FAILED' });
    showNotice(`${PLATFORM_LABELS[target]} 推送失败：${e instanceof Error ? e.message : String(e)}`, true);
    return false;
  }
}

async function pushOne(): Promise<void> {
  if (busy.value) return;
  busy.value = true;
  try {
    if (blockingChecks.value.length) {
      showNotice('发布前检查未通过，请查看下方提示', true);
      return;
    }
    if (await pushDraft()) {
      showNotice(`已推送到 ${PLATFORM_LABELS[platform.value]} 草稿箱`);
      await loadDrafts();
    }
  } finally { busy.value = false; }
}

async function pushAll(): Promise<void> {
  if (busy.value) return;
  busy.value = true;
  try {
    let ok = 0;
    for (const p of platforms) {
      if (await pushDraft(p)) ok += 1;
    }
    showNotice(`已批量推送 ${ok}/${platforms.length} 个平台草稿`);
    await loadDrafts();
  } finally { busy.value = false; }
}

async function removeDraft(id: string): Promise<void> {
  await api.deleteDraft(id);
  await loadDrafts();
}

async function markPublished(id: string): Promise<void> {
  await api.markDraftPublished(id);
  showNotice('已标记该草稿为已发布');
  await loadDrafts();
}

function openDraftUrl(): void {
  const url = currentGuide.value?.draftUrl;
  if (url) window.open(url, '_blank', 'noopener');
}

function summary(markdown: string): string {
  return toPlainText(markdown, 40);
}
</script>

<template>
  <aside class="publish-panel">
    <div class="publish-head">
      <span class="eyebrow">PUBLISH · 多平台排版</span>
      <div class="step-strip"><span>1 排版</span><i>→</i><span>2 草稿</span><i>→</i><span>3 后台发布</span></div>
    </div>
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
    <div class="checks">
      <div v-for="c in checks" :key="c.code" class="check-row" :class="{ bad: !c.passed }">
        <span class="check-mark">{{ c.passed ? '✓' : '!' }}</span>
        <span class="check-label">{{ c.label }}</span>
        <span class="check-hint">{{ c.hint }}</span>
      </div>
    </div>
    <div class="preview" v-html="html" />
    <div class="publish-actions">
      <button class="primary-btn" @click="copyHtml">一键复制排版</button>
      <button class="secondary-btn" :disabled="busy" @click="pushOne">推送草稿</button>
    </div>
    <div class="publish-actions">
      <button class="secondary-btn all-btn" :disabled="busy" @click="pushAll">四平台一键推送</button>
      <button v-if="currentGuide" class="secondary-btn" @click="openDraftUrl">打开后台 ↗</button>
    </div>
    <p v-if="currentGuide" class="guide-line">{{ currentGuide.steps.join(' → ') }}</p>
    <div v-if="notice" class="notice-line" :class="{ error: noticeError }">{{ notice }}</div>
    <div class="draft-list">
      <strong>草稿箱 · 标记已发布</strong>
      <div v-for="d in drafts" :key="d.id" class="draft-item">
        <span class="draft-platform">{{ PLATFORM_LABELS[d.platform] }}</span>
        <span class="draft-title">{{ d.title }} · {{ summary(d.markdown) }}</span>
        <button class="mini-btn ok" title="标记已发布" @click="markPublished(d.id)">✓</button>
        <button class="mini-btn" title="删除草稿" @click="removeDraft(d.id)">删</button>
      </div>
      <div v-if="!drafts.length" class="draft-empty">暂无草稿</div>
    </div>
  </aside>
</template>

<style scoped>
.publish-panel { width: 320px; min-width: 320px; display: flex; flex-direction: column; border-left: 1px solid var(--line); background: linear-gradient(180deg, var(--sky-2), var(--sheet-soft)); padding: 16px; box-sizing: border-box; }
.publish-head { margin-bottom: 12px; }
.step-strip { display: flex; align-items: center; gap: 6px; margin-top: 6px; font-size: 9.5px; color: var(--ink-4); font-family: var(--font-mono); }
.step-strip i { font-style: normal; color: var(--sky); }
.platform-tabs { display: flex; gap: 3px; padding: 3px; margin-bottom: 10px; background: var(--mist); border: 1px solid var(--line); border-radius: 10px; }
.platform-btn {
  flex: 1; padding: 6px 2px; border: 0; background: transparent; border-radius: 7px;
  font-size: 10.5px; color: var(--ink-3); transition: background .16s ease, color .16s ease;
}
.platform-btn:hover { color: var(--sea-deep); }
.platform-btn.active { background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; font-weight: 600; box-shadow: 0 2px 7px rgba(43, 144, 163, .22); }
.publish-title { width: 100%; padding: 8px 10px; border: 1px solid var(--line); border-radius: 10px; font-size: 12px; margin-bottom: 8px; background: var(--sheet); font-family: var(--font-display); }
.checks { display: flex; flex-direction: column; gap: 3px; margin-bottom: 8px; max-height: 124px; overflow-y: auto; }
.check-row { display: flex; align-items: center; gap: 5px; font-size: 10px; color: var(--ink-3); }
.check-row.bad { color: #c96a5b; }
.check-mark { width: 13px; text-align: center; font-weight: 700; color: var(--leaf-deep); }
.check-row.bad .check-mark { color: #c96a5b; }
.check-label { flex: none; font-weight: 600; }
.check-hint { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.preview { flex: 1; min-height: 140px; overflow-y: auto; background: var(--sheet); border: 1px solid var(--line); border-top: 3px solid var(--sky); border-radius: 12px; padding: 14px; font-size: 12px; box-shadow: var(--shadow-1); }
.publish-actions { display: flex; gap: 7px; margin-top: 8px; }
.primary-btn, .secondary-btn { flex: 1; padding: 7px; border-radius: 9px; font-size: 11.5px; transition: all .15s ease; }
.primary-btn { border: 0; background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; box-shadow: 0 2px 8px rgba(43, 144, 163, .2); }
.primary-btn:hover { box-shadow: 0 4px 12px rgba(43, 144, 163, .28); }
.secondary-btn { background: var(--sheet); color: var(--ink-2); border: 1px solid var(--line-strong); }
.secondary-btn:hover:not(:disabled) { border-color: var(--sea); color: var(--sea-deep); background: var(--sea-soft); }
.secondary-btn:disabled { opacity: .45; }
.all-btn { font-weight: 600; }
.guide-line { margin: 8px 0 0; font-size: 10px; color: var(--ink-3); line-height: 1.5; }
.notice-line { margin-top: 8px; font-size: 10.5px; color: var(--leaf-deep); }
.notice-line.error { color: #c96a5b; }
.draft-list { margin-top: 12px; padding-top: 10px; border-top: 1px solid var(--line); font-size: 11px; display: flex; flex-direction: column; gap: 5px; }
.draft-list > strong { font-family: var(--font-mono); font-size: 9px; letter-spacing: .14em; color: var(--ink-3); text-transform: uppercase; }
.draft-item { display: flex; align-items: center; gap: 6px; padding: 6px 8px; background: var(--sheet); border: 1px solid var(--line); border-radius: 9px; }
.draft-platform { color: var(--sea-deep); background: var(--sea-soft); padding: 1px 7px; border-radius: 10px; font-size: 10px; white-space: nowrap; }
.draft-title { flex: 1; color: var(--ink-2); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.draft-empty { color: var(--ink-4); font-size: 10.5px; padding: 4px 2px; }
.mini-btn { border: 0; background: transparent; color: #c96a5b; cursor: pointer; font-size: 11px; }
.mini-btn.ok { color: var(--leaf-deep); }
.mini-btn:hover { text-decoration: underline; }
</style>

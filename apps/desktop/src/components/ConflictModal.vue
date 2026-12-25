<script setup lang="ts">
import { computed, ref } from 'vue';
import { ApiClient, ApiError } from '@vaultflow/api-sdk';
import type { ConflictResolution, SyncConflictView } from '@vaultflow/shared-types';
import { getApiBaseUrl } from '../apiBase';

const props = defineProps<{ conflicts: SyncConflictView[] }>();
const emit = defineEmits<{ close: []; resolved: []; notify: [message: string] }>();

const api = new ApiClient({
  baseUrl: () => getApiBaseUrl(),
  getToken: () => localStorage.getItem('workbench.token.v1'),
});

const index = ref(0);
const busy = ref(false);
const error = ref('');
const current = computed(() => props.conflicts[index.value] ?? null);

function excerpt(text: string | null): string {
  return (text || '（空）').slice(0, 600);
}

async function resolve(choice: ConflictResolution): Promise<void> {
  if (!current.value) return;
  busy.value = true;
  error.value = '';
  try {
    await api.resolveConflict(current.value.id, choice);
    const label = choice === 'KEEP_LOCAL' ? '保留本地' : choice === 'KEEP_REMOTE' ? '保留云端' : '另存为冲突副本';
    emit('notify', `冲突已处理：${label}`);
    if (index.value + 1 < props.conflicts.length) index.value += 1;
    else emit('resolved');
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <div class="cf-mask" @click.self="emit('close')">
    <section class="cf-dialog" role="dialog" aria-modal="true" aria-label="同步冲突处理">
      <header class="cf-head">
        <div>
          <span class="eyebrow">SYNC CONFLICT · 同步冲突</span>
          <h3>多端同时修改了同一篇笔记</h3>
        </div>
        <span class="cf-count">{{ Math.min(index + 1, conflicts.length) }} / {{ conflicts.length }}</span>
      </header>
      <p class="cf-tip">为避免静默覆盖，请选择处理方式。未处理的冲突会保留在待办中，稍后可再次处理。</p>

      <template v-if="current">
        <div class="cf-columns">
          <div class="cf-side">
            <div class="cf-side-head"><strong>本地版本</strong><span>{{ current.localUpdatedAt || '' }}</span></div>
            <h4>{{ current.localTitle || '未命名' }}</h4>
            <pre>{{ excerpt(current.localContentMd) }}</pre>
          </div>
          <div class="cf-side cloud">
            <div class="cf-side-head"><strong>云端 / 远端版本</strong><span>{{ current.remoteUpdatedAt || '' }}</span></div>
            <h4>{{ current.remoteTitle || '未命名' }}</h4>
            <pre>{{ excerpt(current.remoteContentMd) }}</pre>
          </div>
        </div>
        <div class="cf-actions">
          <button class="cf-btn" :disabled="busy" @click="resolve('KEEP_LOCAL')">保留本地</button>
          <button class="cf-btn primary" :disabled="busy" @click="resolve('KEEP_REMOTE')">保留云端</button>
          <button class="cf-btn" :disabled="busy" @click="resolve('SAVE_COPY')">另存为冲突副本</button>
        </div>
        <p v-if="error" class="cf-error">{{ error }}</p>
      </template>
      <div class="cf-foot"><button class="cf-link" @click="emit('close')">稍后处理</button></div>
    </section>
  </div>
</template>

<style scoped>
.cf-mask { position: fixed; inset: 0; z-index: 95; display: flex; align-items: center; justify-content: center; background: rgba(30, 58, 70, .34); backdrop-filter: blur(3px); }
.cf-dialog { width: min(880px, 94vw); max-height: 86vh; overflow-y: auto; padding: 22px 24px; border-radius: 14px; background: var(--sheet); border: 1px solid var(--line); box-shadow: 0 18px 48px rgba(30, 58, 70, .18); }
.cf-head { display: flex; align-items: flex-start; justify-content: space-between; }
.cf-head h3 { margin: 4px 0 0; font: 600 18px/1.4 var(--font-display); color: var(--ink); }
.cf-count { font-family: var(--font-mono); font-size: 12px; color: var(--sea-deep); background: var(--sea-soft); padding: 4px 10px; border-radius: 20px; }
.cf-tip { margin: 10px 0 14px; font-size: 12px; color: var(--ink-3); }
.cf-columns { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
.cf-side { padding: 12px; border: 1px solid var(--line); border-radius: 11px; background: var(--sky-1); }
.cf-side.cloud { background: var(--sea-soft); border-color: #c5e3ea; }
.cf-side-head { display: flex; justify-content: space-between; font-size: 11px; color: var(--sea-deep); }
.cf-side-head span { font-family: var(--font-mono); color: var(--ink-4); font-size: 10px; }
.cf-side h4 { margin: 7px 0; font-size: 13px; color: var(--ink); }
.cf-side pre { margin: 0; max-height: 260px; overflow-y: auto; white-space: pre-wrap; word-break: break-word; font: 11px/1.6 var(--font-mono); color: var(--ink-2); }
.cf-actions { display: flex; gap: 8px; margin-top: 16px; }
.cf-btn { flex: 1; height: 36px; border: 1px solid var(--line-strong); border-radius: 9px; background: var(--sheet); color: var(--ink-2); font-size: 12px; cursor: pointer; }
.cf-btn:hover:not(:disabled) { border-color: var(--sea); color: var(--sea-deep); }
.cf-btn.primary { border: 0; background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; }
.cf-btn:disabled { opacity: .5; }
.cf-error { margin: 10px 0 0; color: #b65445; font-size: 11px; }
.cf-foot { margin-top: 12px; text-align: right; }
.cf-link { border: 0; background: transparent; color: var(--ink-3); font-size: 11px; cursor: pointer; }
</style>

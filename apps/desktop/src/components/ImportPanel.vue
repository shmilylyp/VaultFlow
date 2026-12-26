<script setup lang="ts">
import { ref } from 'vue';
import { ApiClient, ApiError } from '@vaultflow/api-sdk';
import type { ImportCommitResult, ImportPreview } from '@vaultflow/shared-types';
import { useNoteStore } from '../stores/notes';
import { getApiBaseUrl } from '../apiBase';

const emit = defineEmits<{ notify: [message: string]; imported: [] }>();

const api = new ApiClient({
  baseUrl: () => getApiBaseUrl(),
  getToken: () => localStorage.getItem('workbench.token.v1'),
});

const noteStore = useNoteStore();
const source = ref('');
const file = ref<File | null>(null);
const preview = ref<ImportPreview | null>(null);
const result = ref<ImportCommitResult | null>(null);
const busy = ref(false);
const error = ref('');

function pick(e: Event): void {
  const input = e.target as HTMLInputElement;
  file.value = input.files?.[0] ?? null;
  preview.value = null;
  result.value = null;
  error.value = '';
}

async function doPreview(): Promise<void> {
  if (!file.value) return;
  busy.value = true;
  error.value = '';
  try {
    preview.value = await api.importPreview(file.value, file.value.name, source.value || undefined);
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  } finally {
    busy.value = false;
  }
}

async function doCommit(): Promise<void> {
  if (!file.value) return;
  busy.value = true;
  error.value = '';
  try {
    result.value = await api.importCommit(file.value, file.value.name, source.value || undefined);
    for (const id of result.value.noteIds ?? []) noteStore.restoreImportedNote(await api.getNote(id));
    noteStore.flush();
    emit('notify', `导入完成：${result.value.imported} 篇笔记、${result.value.attachments} 个附件`);
    emit('imported');
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <div class="imp-wrap">
    <div class="pane-head">
      <div>
        <h3>多平台一键导入</h3>
        <p>把 Obsidian 仓库、flomo 导出包或标准 Markdown 文件夹打包为 ZIP，一键迁入知识库。</p>
      </div>
      <span class="pane-badge">MIGRATE</span>
    </div>
    <div class="imp-cards">
      <div><strong>Obsidian</strong><span>保留 [[双链]] 与 frontmatter 标签，![[附件]] 自动转为站内附件链接</span></div>
      <div><strong>flomo</strong><span>支持 HTML / CSV 导出包，按条生成笔记并提取 #标签</span></div>
      <div><strong>Markdown 文件夹</strong><span>按目录结构导入为笔记本，自动识别标签</span></div>
    </div>
    <div class="form-grid two">
      <label class="s-field"><span>选择 ZIP 导入包（≤ 50MB）</span><input type="file" accept=".zip,application/zip" @change="pick" /></label>
      <label class="s-field"><span>来源格式（留空自动识别）</span>
        <select v-model="source">
          <option value="">自动识别</option>
          <option value="OBSIDIAN">Obsidian 仓库</option>
          <option value="FLOMO">flomo 导出包</option>
          <option value="MARKDOWN">标准 Markdown 文件夹</option>
        </select>
      </label>
    </div>
    <div class="s-actions">
      <button class="s-secondary" :disabled="!file || busy" @click="doPreview">预览内容</button>
      <button class="s-primary" :disabled="!file || busy" @click="doCommit">确认导入</button>
    </div>
    <div v-if="preview" class="imp-result">
      <strong>识别为 {{ preview.source }}：{{ preview.totalNotes }} 篇笔记 · {{ preview.totalAttachments }} 个附件</strong>
      <p v-if="preview.sampleTitles.length">示例：{{ preview.sampleTitles.join('、') }}</p>
      <p v-if="preview.attachmentNames.length">附件：{{ preview.attachmentNames.join('、') }}</p>
    </div>
    <div v-if="result" class="imp-result ok">
      <strong>导入成功：{{ result.imported }} 篇笔记 · {{ result.attachments }} 个附件 · 跳过 {{ result.skipped }}</strong>
      <p v-if="result.titles.length">已导入：{{ result.titles.join('、') }}</p>
    </div>
    <p v-if="error" class="s-status err">{{ error }}</p>
  </div>
</template>

<style scoped>
.imp-cards { display: grid; grid-template-columns: repeat(3, 1fr); gap: 9px; margin-bottom: 14px; }
.imp-cards > div { padding: 10px 12px; background: var(--sky-1); border: 1px solid var(--line); border-radius: 10px; display: flex; flex-direction: column; gap: 5px; }
.imp-cards strong { font-size: 12px; color: var(--sea-deep); }
.imp-cards span { font-size: 10.5px; line-height: 1.55; color: var(--ink-3); }
.imp-result { margin-top: 12px; padding: 10px 12px; background: var(--mist); border: 1px solid var(--line); border-radius: 10px; font-size: 11.5px; color: var(--ink-2); }
.imp-result.ok { background: var(--sea-soft); border-color: #c5e3ea; }
.imp-result p { margin: 6px 0 0; font-size: 10.5px; color: var(--ink-3); }
</style>

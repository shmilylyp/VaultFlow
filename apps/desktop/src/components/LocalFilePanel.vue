<script setup lang="ts">
import { onMounted, watch } from 'vue';
import type { Note } from '@vaultflow/shared-types';
import { useLocalFiles } from '../stores/localFiles';

const props = defineProps<{
  note: Note | null;
  notes: Note[];
  folderPaths: Record<string, string>;
  loggedIn: boolean;
}>();

const emit = defineEmits<{ notify: [message: string]; 'export-request': [] }>();
const { directory, defaultDirectory, lastFilePath, status, busy, loadConfig, saveNote, exportNotes, reveal } = useLocalFiles();

watch(() => props.loggedIn, () => { void loadConfig(props.loggedIn); });
onMounted(() => { void loadConfig(props.loggedIn); });

async function handleSave(): Promise<void> {
  if (!props.note) return;
  try {
    emit('notify', await saveNote(props.note, props.note.folderId ? props.folderPaths[props.note.folderId] : undefined, props.loggedIn));
  } catch { /* 错误信息写入 status */ }
}

async function handleExport(): Promise<void> {
  try {
    emit('notify', await exportNotes(props.notes, props.folderPaths, props.loggedIn));
  } catch { /* 错误信息写入 status */ }
}

async function handleReveal(): Promise<void> {
  try {
    emit('notify', await reveal());
  } catch { /* 错误信息写入 status */ }
}
</script>

<template>
  <div class="local-file-panel">
    <div class="panel-head">
      <div>
        <h3>本地文件保存</h3>
        <p>将笔记写成 .md 文件落盘到本机，并一键打开文件所在目录。</p>
      </div>
      <span class="badge">LOCAL</span>
    </div>

    <div v-if="!loggedIn" class="login-tip">登录后可使用服务端落盘与「打开所在目录」；未登录时保存会退化为浏览器下载。</div>

    <label class="dir-field">
      <span>保存目录</span>
      <input v-model="directory" placeholder="留空则使用默认目录（文档/VaultFlow）" :disabled="busy" />
    </label>
    <div v-if="defaultDirectory" class="default-hint">默认目录：{{ defaultDirectory }}</div>

    <div class="actions">
      <button class="primary-btn" :disabled="busy || !note" @click="handleSave">
        {{ busy ? '处理中…' : '保存当前笔记' }}
      </button>
      <button class="secondary-btn" :disabled="busy || notes.length === 0" @click="handleExport">导出全部 .md</button>
      <button class="primary-btn" :disabled="notes.length === 0" @click="emit('export-request')">多格式导出…</button>
      <button class="secondary-btn" :disabled="busy || !lastFilePath" @click="handleReveal">打开所在目录</button>
    </div>

    <div v-if="lastFilePath" class="last-file">
      <span>最近保存：</span>
      <code>{{ lastFilePath }}</code>
      <button class="link-btn" :disabled="busy" @click="handleReveal">打开目录</button>
    </div>
    <div v-if="status" class="status">{{ status }}</div>
  </div>
</template>

<style scoped>
.local-file-panel { padding: 24px 28px 28px; max-width: 820px; }
.panel-head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 20px; padding-bottom: 14px; border-bottom: 1px solid var(--line); }
.panel-head h3 { margin: 0; font-family: var(--font-display); font-size: 18px; font-weight: 600; color: var(--ink); }
.panel-head p { margin: 6px 0 0; font-size: 11.5px; color: var(--ink-3); line-height: 1.6; }
.badge { padding: 3px 9px; border: 1px solid #cce8d6; border-radius: 20px; background: var(--leaf-soft); color: var(--leaf-deep); font-family: var(--font-mono); font-size: 9px; font-weight: 700; letter-spacing: .14em; }
.login-tip { margin-bottom: 16px; padding: 10px 12px; border-radius: 10px; background: var(--sky-soft); border: 1px solid #d2e8f6; color: #2c6f93; font-size: 12px; }
.dir-field { display: grid; gap: 6px; }
.dir-field span { font-size: 11.5px; font-weight: 600; color: var(--ink-2); }
.dir-field input {
  height: 39px; padding: 0 12px; border: 1px solid var(--line); border-radius: 9px;
  font-size: 12.5px; color: var(--ink); outline: none; background: var(--sheet-soft);
}
.dir-field input:focus { border-color: var(--sea); background: var(--sheet); }
.default-hint { margin-top: 6px; font-size: 11px; color: var(--ink-4); }
.actions { display: flex; flex-wrap: wrap; gap: 9px; margin-top: 18px; padding-top: 16px; border-top: 1px dashed var(--line); }
.primary-btn, .secondary-btn {
  height: 36px; padding: 0 16px; border-radius: 9px; font-size: 12px; cursor: pointer;
  transition: all .15s ease;
}
.primary-btn { border: 0; background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; font-weight: 600; box-shadow: 0 3px 10px rgba(43, 144, 163, .22); }
.primary-btn:hover:not(:disabled) { box-shadow: 0 5px 14px rgba(43, 144, 163, .28); }
.secondary-btn { border: 1px solid var(--line-strong); background: var(--sheet); color: var(--ink-2); }
.secondary-btn:hover:not(:disabled) { border-color: var(--sea); color: var(--sea-deep); background: var(--sea-soft); }
.primary-btn:disabled, .secondary-btn:disabled { opacity: .45; }
.last-file {
  display: flex; align-items: center; flex-wrap: wrap; gap: 8px; margin-top: 18px;
  padding: 10px 12px; border-radius: 10px; background: var(--sheet-soft);
  border: 1px solid var(--line-soft); font-size: 11.5px; color: var(--ink-3);
}
.last-file code { font-family: var(--font-mono); font-size: 11px; color: var(--ink); word-break: break-all; }
.link-btn { border: 0; background: transparent; color: var(--sea); font-size: 11.5px; cursor: pointer; }
.link-btn:hover { text-decoration: underline; }
.status { margin-top: 12px; font-size: 12px; color: var(--leaf-deep); word-break: break-all; }
</style>

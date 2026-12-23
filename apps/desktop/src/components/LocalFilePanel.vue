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

const emit = defineEmits<{ notify: [message: string] }>();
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
      <button class="secondary-btn" :disabled="busy || notes.length === 0" @click="handleExport">导出全部笔记</button>
      <button class="secondary-btn" :disabled="busy || !lastFilePath" @click="handleReveal">📂 打开所在目录</button>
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
.local-file-panel { padding: 24px; max-width: 820px; }
.panel-head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 20px; }
.panel-head h3 { margin: 0; font-size: 17px; color: #111827; }
.panel-head p { margin: 6px 0 0; font-size: 12px; color: #6b7280; }
.badge { padding: 3px 8px; border-radius: 6px; background: #dbeafe; color: #1d4ed8; font-size: 10px; font-weight: 700; }
.login-tip { margin-bottom: 16px; padding: 10px 12px; border-radius: 8px; background: #fffbeb; color: #92400e; font-size: 12px; }
.dir-field { display: grid; gap: 6px; }
.dir-field span { font-size: 12px; font-weight: 600; color: #374151; }
.dir-field input {
  height: 38px; padding: 0 12px; border: 1px solid #d1d5db; border-radius: 7px;
  font-size: 13px; color: #111827; outline: none;
}
.dir-field input:focus { border-color: #2563eb; box-shadow: 0 0 0 3px #dbeafe; }
.default-hint { margin-top: 6px; font-size: 11px; color: #9ca3af; }
.actions { display: flex; flex-wrap: wrap; gap: 10px; margin-top: 18px; }
.primary-btn, .secondary-btn {
  height: 36px; padding: 0 16px; border-radius: 7px; font-size: 13px; cursor: pointer;
}
.primary-btn { border: 0; background: #2563eb; color: #fff; font-weight: 600; }
.primary-btn:hover { background: #1d4ed8; }
.secondary-btn { border: 1px solid #d1d5db; background: #fff; color: #374151; }
.secondary-btn:hover { background: #f9fafb; }
.primary-btn:disabled, .secondary-btn:disabled { opacity: .5; cursor: default; }
.last-file {
  display: flex; align-items: center; flex-wrap: wrap; gap: 8px; margin-top: 18px;
  padding: 10px 12px; border-radius: 7px; background: #f9fafb; font-size: 12px; color: #6b7280;
}
.last-file code { color: #111827; word-break: break-all; }
.link-btn { border: 0; background: transparent; color: #2563eb; font-size: 12px; cursor: pointer; }
.status { margin-top: 12px; font-size: 12px; color: #059669; word-break: break-all; }
</style>

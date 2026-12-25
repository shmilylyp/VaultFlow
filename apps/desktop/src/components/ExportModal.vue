<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import type { Note } from '@vaultflow/shared-types';
import {
  buildVirtualFiles,
  FORMAT_META,
  PLATFORM_NAMES,
  runExport,
  type ExportDestination,
  type ExportFormat,
  type ExportOptions,
  type ExportPlatform,
} from '../stores/export';

const props = defineProps<{
  open: boolean;
  notes: Note[];
  filteredNotes: Note[];
  initialIds: string[];
  folderPaths: Record<string, string>;
  loggedIn: boolean;
  defaultDirectory: string;
  fullBackupBusy?: boolean;
}>();

const emit = defineEmits<{
  close: [];
  notify: [message: string];
  saved: [filePath: string | null];
  'full-backup': [];
}>();

const PREF_KEY = 'vaultflow.export-options.v1';
type Scope = 'picked' | 'visible' | 'all';

function loadPrefs(): Pick<ExportOptions, 'format' | 'platform' | 'frontmatter' | 'folderStructure' | 'destination'> {
  const fallback = {
    format: 'md' as ExportFormat,
    platform: 'wechat' as ExportPlatform,
    frontmatter: true,
    folderStructure: true,
    destination: 'download-zip' as ExportDestination,
  };
  try {
    const raw = localStorage.getItem(PREF_KEY);
    return raw ? { ...fallback, ...(JSON.parse(raw) as Partial<typeof fallback>) } : fallback;
  } catch {
    return fallback;
  }
}

const prefs = reactive(loadPrefs());
const scope = ref<Scope>('picked');
const directory = ref(props.defaultDirectory);
const submitting = ref(false);
const resultText = ref('');

watch(() => props.defaultDirectory, (value) => {
  if (value && !directory.value) directory.value = value;
});

watch(() => props.open, (open) => {
  if (!open) return;
  resultText.value = '';
  scope.value = props.initialIds.length ? 'picked' : 'visible';
  directory.value = props.defaultDirectory || directory.value;
});

watch(prefs, (value) => {
  try { localStorage.setItem(PREF_KEY, JSON.stringify(value)); } catch { /* 忽略存储受限 */ }
}, { deep: true });

const activeNotes = computed(() => props.notes.filter((n) => !n.isDeleted));
const visibleNotes = computed(() => props.filteredNotes.filter((n) => !n.isDeleted));
const pickedNotes = computed(() => {
  const ids = new Set(props.initialIds);
  return activeNotes.value.filter((n) => ids.has(n.id));
});

const scopedNotes = computed<Note[]>(() => {
  if (scope.value === 'picked') return pickedNotes.value;
  if (scope.value === 'visible') return visibleNotes.value;
  return activeNotes.value;
});

const options = computed<ExportOptions>(() => ({
  ...prefs,
  directory: prefs.destination.startsWith('disk') ? directory.value.trim() : undefined,
}));

const previewFiles = computed(() => buildVirtualFiles(scopedNotes.value, options.value, props.folderPaths));

const formats: { key: ExportFormat; label: string; ext: string; desc: string }[] = [
  { key: 'md', label: FORMAT_META.md.label, ext: FORMAT_META.md.ext, desc: FORMAT_META.md.desc },
  { key: 'html', label: FORMAT_META.html.label, ext: FORMAT_META.html.ext, desc: FORMAT_META.html.desc },
  { key: 'txt', label: FORMAT_META.txt.label, ext: FORMAT_META.txt.ext, desc: FORMAT_META.txt.desc },
  { key: 'json', label: FORMAT_META.json.label, ext: FORMAT_META.json.ext, desc: FORMAT_META.json.desc },
  { key: 'platform', label: FORMAT_META.platform.label, ext: FORMAT_META.platform.ext, desc: FORMAT_META.platform.desc },
];

const destinations: { key: ExportDestination; label: string; desc: string; needLogin: boolean }[] = [
  { key: 'download-zip', label: '下载文件包', desc: '逐篇生成并打包 ZIP（单篇直接下载）', needLogin: false },
  { key: 'download-merged', label: '合并单文件', desc: '按格式合并为一个文件，便于归档', needLogin: false },
  { key: 'disk-files', label: '写入本机目录', desc: '按目录结构落盘到本地文件夹', needLogin: true },
  { key: 'disk-zip', label: '落盘为 ZIP', desc: '将压缩包写入本机目录', needLogin: true },
];

function setPlatform(key: string): void {
  prefs.platform = key as ExportPlatform;
}

function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' && props.open && !submitting.value) emit('close');
}
watch(() => props.open, (open) => {
  if (open) window.addEventListener('keydown', onKeydown);
  else window.removeEventListener('keydown', onKeydown);
});
onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown));

async function submit(): Promise<void> {
  if (!scopedNotes.value.length || submitting.value) return;
  submitting.value = true;
  resultText.value = '';
  try {
    const message = await runExport(scopedNotes.value, options.value, props.folderPaths);
    resultText.value = message;
    emit('notify', message);
    if (options.value.destination.startsWith('disk')) emit('saved', directory.value.trim() || null);
  } catch (e) {
    resultText.value = `导出失败：${e instanceof Error ? e.message : String(e)}`;
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <div v-if="open" class="ex-mask" @click.self="!submitting && emit('close')">
    <div class="ex-modal" role="dialog" aria-modal="true" aria-label="导出笔记">
      <div class="ex-head">
        <div>
          <span class="ex-eyebrow">EXPORT CENTER · 导出中心</span>
          <h3>导出笔记</h3>
          <p>单篇或批量，多格式离线下载；登录后可直写本机目录。</p>
        </div>
        <button class="ex-close" title="关闭（Esc）" :disabled="submitting" @click="emit('close')">×</button>
      </div>

      <div class="ex-body">
        <div class="ex-block">
          <div class="ex-label"><span>1 · 导出范围</span><em>{{ scopedNotes.length }} 篇</em></div>
          <div class="ex-scope-row">
            <button class="ex-chip" :class="{ active: scope === 'picked' }" :disabled="!pickedNotes.length" @click="scope = 'picked'">
              当前选择 <b>{{ pickedNotes.length }}</b>
            </button>
            <button class="ex-chip" :class="{ active: scope === 'visible' }" :disabled="!visibleNotes.length" @click="scope = 'visible'">
              当前列表 <b>{{ visibleNotes.length }}</b>
            </button>
            <button class="ex-chip" :class="{ active: scope === 'all' }" :disabled="!activeNotes.length" @click="scope = 'all'">
              全部笔记 <b>{{ activeNotes.length }}</b>
            </button>
          </div>
        </div>

        <div class="ex-block">
          <div class="ex-label"><span>2 · 文件格式</span><em>离线可用</em></div>
          <div class="ex-format-grid">
            <button
              v-for="item in formats"
              :key="item.key"
              class="ex-format-card"
              :class="{ active: prefs.format === item.key }"
              @click="prefs.format = item.key"
            >
              <strong>{{ item.label }} <code>{{ item.ext }}</code></strong>
              <span>{{ item.desc }}</span>
            </button>
          </div>
          <div v-if="prefs.format === 'platform'" class="ex-inline-row">
            <span>目标平台</span>
            <button
              v-for="(label, key) in PLATFORM_NAMES"
              :key="key"
              class="ex-mini"
              :class="{ active: prefs.platform === key }"
              @click="setPlatform(key)"
            >{{ label }}</button>
          </div>
          <div class="ex-checks">
            <label v-if="prefs.format === 'md'">
              <input v-model="prefs.frontmatter" type="checkbox" />
              <span>包含 YAML 元数据（标题 / 标签 / 目录 / 时间）</span>
            </label>
            <label>
              <input v-model="prefs.folderStructure" type="checkbox" />
              <span>按目录建立子文件夹</span>
            </label>
          </div>
        </div>

        <div class="ex-block">
          <div class="ex-label"><span>3 · 输出方式</span></div>
          <div class="ex-dest-grid">
            <button
              v-for="item in destinations"
              :key="item.key"
              class="ex-dest-card"
              :class="{ active: prefs.destination === item.key }"
              :disabled="item.needLogin && !loggedIn"
              @click="prefs.destination = item.key"
            >
              <strong>{{ item.label }}<em v-if="item.needLogin && !loggedIn">需登录</em></strong>
              <span>{{ item.desc }}</span>
            </button>
          </div>
          <label v-if="prefs.destination.startsWith('disk')" class="ex-dir-field">
            <span>保存目录</span>
            <input v-model="directory" placeholder="留空使用默认目录（文档/VaultFlow）" />
            <small v-if="defaultDirectory">默认：{{ defaultDirectory }}</small>
          </label>
        </div>

        <div class="ex-block ex-preview">
          <div class="ex-label"><span>文件预览</span><em>{{ previewFiles.length }} 个文件</em></div>
          <ul v-if="previewFiles.length">
            <li v-for="file in previewFiles.slice(0, 6)" :key="file.path">
              <span class="ex-file-icon">{{ FORMAT_META[prefs.format].ext.replace('.', '').toUpperCase() }}</span>
              <code>{{ file.path }}</code>
            </li>
            <li v-if="previewFiles.length > 6" class="ex-more">… 另有 {{ previewFiles.length - 6 }} 个文件</li>
          </ul>
          <div v-else class="ex-empty">当前范围没有可导出的笔记</div>
        </div>
      </div>

      <div class="ex-foot">
        <span v-if="resultText" class="ex-result" :class="{ error: resultText.startsWith('导出失败') }">{{ resultText }}</span>
        <span v-else class="ex-tip">导出内容全部在本机生成，不上传笔记正文。</span>
        <div class="ex-foot-actions">
          <button class="ex-backup" :disabled="submitting || fullBackupBusy" title="标准 Markdown 文件夹 ZIP，包含全部笔记与附件" @click="emit('full-backup')">
            {{ fullBackupBusy ? '打包中…' : '一键全量备份（含附件）' }}
          </button>
          <button class="ex-fade" :disabled="submitting" @click="emit('close')">取消</button>
          <button class="ex-submit" :disabled="submitting || !scopedNotes.length" @click="submit">
            {{ submitting ? '导出中…' : '开始导出' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.ex-mask { position: fixed; inset: 0; z-index: 1200; display: grid; place-items: center; padding: 22px; background: rgba(24, 54, 66, .3); backdrop-filter: blur(4px); }
.ex-modal { width: min(760px, 100%); max-height: min(90vh, 860px); display: flex; flex-direction: column; background: var(--sheet); border: 1px solid #cfe6ee; border-radius: 16px; box-shadow: 0 24px 60px rgba(30, 58, 70, .2); overflow: hidden; }
.ex-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; padding: 20px 24px 16px; background: linear-gradient(120deg, #f1f9fd, #e9f7f4); border-bottom: 1px solid var(--line); }
.ex-eyebrow { font-family: var(--font-mono); font-size: 9.5px; letter-spacing: .15em; color: var(--sea); }
.ex-head h3 { margin: 5px 0 3px; font-family: var(--font-display); font-size: 19px; color: var(--ink); }
.ex-head p { margin: 0; font-size: 11.5px; color: var(--ink-3); }
.ex-close { width: 30px; height: 30px; border: 1px solid var(--line); border-radius: 8px; background: rgba(255,255,255,.7); color: var(--ink-3); font-size: 19px; line-height: 1; cursor: pointer; }
.ex-close:hover { color: var(--sea-deep); border-color: var(--sea); }
.ex-body { flex: 1; overflow-y: auto; padding: 18px 24px 8px; }
.ex-block { margin-bottom: 18px; }
.ex-label { display: flex; align-items: baseline; justify-content: space-between; margin-bottom: 9px; font-size: 12px; font-weight: 700; color: var(--ink-2); }
.ex-label em { font-style: normal; font-family: var(--font-mono); font-size: 10.5px; color: var(--ink-4); }
.ex-scope-row { display: flex; flex-wrap: wrap; gap: 8px; }
.ex-chip { height: 34px; padding: 0 14px; border: 1px solid var(--line-strong); border-radius: 9px; background: var(--sheet-soft); color: var(--ink-2); font-size: 12px; cursor: pointer; }
.ex-chip b { margin-left: 5px; font-family: var(--font-mono); font-size: 11px; color: var(--sea); }
.ex-chip.active { border-color: var(--sea); background: var(--sea-soft); color: var(--sea-deep); box-shadow: 0 2px 8px rgba(43,144,163,.12); }
.ex-chip:disabled { opacity: .4; cursor: default; }
.ex-format-grid { display: grid; grid-template-columns: repeat(5, 1fr); gap: 8px; }
.ex-format-card { display: flex; flex-direction: column; gap: 5px; padding: 10px; border: 1px solid var(--line); border-radius: 10px; background: var(--sheet-soft); text-align: left; cursor: pointer; transition: all .15s; }
.ex-format-card strong { font-size: 12px; color: var(--ink); }
.ex-format-card strong code { display: block; margin-top: 2px; font-family: var(--font-mono); font-size: 10px; color: var(--sea); font-weight: 500; }
.ex-format-card span { font-size: 10.5px; line-height: 1.4; color: var(--ink-3); }
.ex-format-card:hover { border-color: #a9d5e2; }
.ex-format-card.active { border-color: var(--sea); background: linear-gradient(150deg, #eef9fc, #e8f6f4); box-shadow: 0 3px 10px rgba(43,144,163,.13); }
.ex-inline-row { display: flex; align-items: center; flex-wrap: wrap; gap: 7px; margin-top: 10px; font-size: 11.5px; color: var(--ink-3); }
.ex-mini { height: 28px; padding: 0 11px; border: 1px solid var(--line-strong); border-radius: 8px; background: var(--sheet); color: var(--ink-2); font-size: 11.5px; cursor: pointer; }
.ex-mini.active { border-color: var(--sea); background: var(--sea-soft); color: var(--sea-deep); font-weight: 600; }
.ex-checks { display: flex; flex-wrap: wrap; gap: 18px; margin-top: 11px; }
.ex-checks label { display: flex; align-items: center; gap: 6px; font-size: 11.5px; color: var(--ink-2); cursor: pointer; }
.ex-checks input { accent-color: var(--sea); }
.ex-dest-grid { display: grid; grid-template-columns: repeat(2, 1fr); gap: 8px; }
.ex-dest-card { display: flex; flex-direction: column; gap: 4px; padding: 10px 12px; border: 1px solid var(--line); border-radius: 10px; background: var(--sheet-soft); text-align: left; cursor: pointer; }
.ex-dest-card strong { font-size: 12px; color: var(--ink); }
.ex-dest-card strong em { margin-left: 6px; padding: 1px 6px; border-radius: 10px; background: #edf2f4; color: var(--ink-4); font-style: normal; font-size: 10px; }
.ex-dest-card span { font-size: 10.5px; color: var(--ink-3); }
.ex-dest-card.active { border-color: var(--sea); background: linear-gradient(150deg, #eef9fc, #e8f6f4); }
.ex-dest-card:disabled { opacity: .45; cursor: default; }
.ex-dir-field { display: grid; gap: 5px; margin-top: 10px; }
.ex-dir-field span { font-size: 11.5px; font-weight: 600; color: var(--ink-2); }
.ex-dir-field input { height: 35px; padding: 0 11px; border: 1px solid var(--line); border-radius: 9px; background: var(--sheet); font-size: 12px; color: var(--ink); }
.ex-dir-field input:focus { border-color: var(--sea); }
.ex-dir-field small { font-size: 10.5px; color: var(--ink-4); }
.ex-preview ul { margin: 0; padding: 10px 12px; border: 1px solid var(--line-soft); border-radius: 10px; background: #f7fbfd; list-style: none; max-height: 150px; overflow-y: auto; }
.ex-preview li { display: flex; align-items: center; gap: 8px; padding: 3px 0; font-size: 11.5px; }
.ex-preview code { font-family: var(--font-mono); color: var(--ink-2); word-break: break-all; }
.ex-file-icon { flex: 0 0 auto; padding: 1px 5px; border-radius: 5px; background: var(--leaf-soft); color: var(--leaf-deep); font-family: var(--font-mono); font-size: 9px; font-weight: 700; }
.ex-more { color: var(--ink-4); }
.ex-empty { padding: 14px; border: 1px dashed var(--line); border-radius: 10px; text-align: center; font-size: 12px; color: var(--ink-4); }
.ex-foot { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 12px 24px 16px; border-top: 1px solid var(--line); background: #f8fcfd; }
.ex-tip, .ex-result { font-size: 11px; color: var(--ink-3); }
.ex-result { color: var(--leaf-deep); font-weight: 600; }
.ex-result.error { color: #c85a5a; }
.ex-foot-actions { display: flex; gap: 8px; flex: 0 0 auto; }
.ex-fade, .ex-submit, .ex-backup { height: 35px; padding: 0 14px; border-radius: 9px; font-size: 12px; cursor: pointer; }
.ex-backup { border: 1px solid #bfe0cf; background: var(--leaf-soft); color: var(--leaf-deep); font-weight: 600; }
.ex-backup:disabled { opacity: .5; cursor: default; }
.ex-fade { border: 1px solid var(--line-strong); background: var(--sheet); color: var(--ink-2); }
.ex-submit { border: 0; background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; font-weight: 600; box-shadow: 0 3px 10px rgba(43,144,163,.24); }
.ex-submit:disabled, .ex-fade:disabled { opacity: .45; cursor: default; }
@media (max-width: 720px) {
  .ex-format-grid { grid-template-columns: repeat(2, 1fr); }
  .ex-dest-grid { grid-template-columns: 1fr; }
}
</style>

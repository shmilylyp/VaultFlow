<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue';
import Vditor from 'vditor';
import 'vditor/dist/index.css';
import type { Note } from '@vaultflow/shared-types';

const props = defineProps<{ note: Note | null }>();

const emit = defineEmits<{
  'update:content': [value: string];
  save: [];
}>();

const host = ref<HTMLDivElement | null>(null);
let editor: Vditor | null = null;
let applyingExternalValue = false;
let previewObserver: MutationObserver | null = null;

const MAX_IMAGE_EDGE = 1600;
const IMAGE_QUALITY = 0.82;

function applyValue(value: string): void {
  if (!editor) return;
  applyingExternalValue = true;
  editor.setValue(value, true);
  applyingExternalValue = false;
}

function finalValue(): string {
  return editor?.getValue() ?? props.note?.contentMd ?? '';
}

function maxImageRefId(value: string): number {
  let max = 0;
  for (const match of value.matchAll(/\[vf-img-(\d+)\]:/g)) {
    max = Math.max(max, Number(match[1]) || 0);
  }
  return max;
}

function fileToDataUrl(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.onerror = () => reject(reader.error ?? new Error('读取图片失败'));
    reader.readAsDataURL(file);
  });
}

/** 压缩粘贴/拖入的图片，避免生成几 MB 的单行 base64。 */
async function compressImage(file: File): Promise<string> {
  try {
    const bitmap = await createImageBitmap(file);
    const scale = Math.min(1, MAX_IMAGE_EDGE / Math.max(bitmap.width, bitmap.height));
    const width = Math.max(1, Math.round(bitmap.width * scale));
    const height = Math.max(1, Math.round(bitmap.height * scale));
    const canvas = document.createElement('canvas');
    canvas.width = width;
    canvas.height = height;
    const ctx = canvas.getContext('2d');
    if (!ctx) {
      bitmap.close();
      return fileToDataUrl(file);
    }
    ctx.fillStyle = '#ffffff';
    ctx.fillRect(0, 0, width, height);
    ctx.drawImage(bitmap, 0, 0, width, height);
    bitmap.close();
    const compressed = canvas.toDataURL('image/jpeg', IMAGE_QUALITY);
    return compressed.length < file.size * 1.37 ? compressed : fileToDataUrl(file);
  } catch {
    return fileToDataUrl(file);
  }
}

/**
 * 粘贴/拖入图片时改为「正文短引用 + 文末图片数据」：
 * 正文只占一行，后续内容可顺畅编写；data URI 仍保存在 Markdown 内，离线与同步不受影响。
 */
async function handleImageUpload(files: File[]): Promise<null> {
  const images = files.filter((file) => file.type.startsWith('image/'));
  if (!images.length || !editor) return null;

  const textarea = host.value?.querySelector<HTMLTextAreaElement>('textarea.vditor-sv');
  let nextId = maxImageRefId(finalValue());
  const markers: string[] = [];
  const definitions: string[] = [];

  for (const file of images) {
    try {
      const dataUrl = await compressImage(file);
      const id = `vf-img-${++nextId}`;
      markers.push(`![图片][${id}]`);
      definitions.push(`[${id}]: ${dataUrl}`);
    } catch {
      // 单张图片失败不影响其余图片
    }
  }
  if (!markers.length) return null;

  const current = finalValue();
  const start = textarea?.selectionStart ?? current.length;
  const end = textarea?.selectionEnd ?? current.length;
  const markerText = markers.join('\n');
  const head = current.slice(0, start);
  const tail = current.slice(end);
  const body = `${head}${markerText}${tail}`.replace(/\s+$/, '');
  const nextValue = `${body}\n\n${definitions.join('\n')}`;
  const caret = head.length + markerText.length;

  applyingExternalValue = true;
  editor.setValue(nextValue, true);
  applyingExternalValue = false;
  if (textarea) {
    textarea.focus();
    textarea.setSelectionRange(caret, caret);
  }
  emit('update:content', nextValue);
  return null;
}

/** Vditor 预览动作栏默认混用英文与图标，统一改为中文文字并分离「复制」功能。 */
function localizePreviewActions(): boolean {
  const bar = host.value?.querySelector<HTMLElement>('.vditor-preview__action');
  if (!bar) return false;
  const deviceLabels: Record<string, string> = {
    desktop: '桌面端',
    tablet: '平板',
    mobile: '微信',
  };
  const copyLabels: Record<string, string> = {
    'mp-wechat': '复制到公众号',
    zhihu: '复制到知乎',
  };
  let firstCopy = true;
  bar.querySelectorAll<HTMLButtonElement>('button[data-type]').forEach((btn) => {
    const type = btn.dataset.type ?? '';
    if (deviceLabels[type]) {
      btn.textContent = deviceLabels[type];
      btn.title = deviceLabels[type];
    } else if (copyLabels[type]) {
      btn.textContent = copyLabels[type];
      btn.title = copyLabels[type];
      btn.setAttribute('aria-label', copyLabels[type]);
      btn.classList.remove('vditor-tooltipped', 'vditor-tooltipped__w');
      btn.classList.add('vf-copy-action');
      if (firstCopy) {
        btn.classList.add('vf-copy-first');
        firstCopy = false;
      }
    }
  });
  return true;
}

/** 动作栏由 Vditor 异步创建，需等 DOM 出现后再本地化。 */
function watchPreviewActions(): void {
  if (localizePreviewActions()) return;
  requestAnimationFrame(() => localizePreviewActions());
  setTimeout(() => localizePreviewActions(), 120);
  if (previewObserver || !host.value) return;
  previewObserver = new MutationObserver(() => {
    if (localizePreviewActions()) {
      previewObserver?.disconnect();
      previewObserver = null;
    }
  });
  previewObserver.observe(host.value, { childList: true, subtree: true });
}

onMounted(() => {
  editor = new Vditor(host.value as HTMLElement, {
    value: props.note?.contentMd ?? '',
    mode: 'sv',
    theme: 'classic',
    lang: 'zh_CN',
    // 资源由 vite.config.ts 从 vditor/dist 同步到本地，离线可用
    cdn: `${import.meta.env.BASE_URL}vditor`.replace(/\/$/, ''),
    after: () => {
      // 超长 base64 只占一行横向滚动，不再撑开几十行挡住后续编写
      host.value?.querySelector<HTMLTextAreaElement>('textarea.vditor-sv')?.setAttribute('wrap', 'off');
      watchPreviewActions();
    },
    height: '100%',
    minHeight: 320,
    placeholder: '开始记录…支持 Markdown、代码高亮与快捷键',
    cache: { enable: false },
    counter: { enable: true, type: 'markdown' },
    upload: { multiple: true, handler: handleImageUpload },
    preview: {
      delay: 200,
      hljs: { enable: true, style: 'github', lineNumber: true },
    },
    input: (value: string) => {
      if (applyingExternalValue || value === props.note?.contentMd) return;
      emit('update:content', value);
    },
    keydown: (event: KeyboardEvent) => {
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 's') {
        event.preventDefault();
        emit('save');
      }
    },
  });
});

watch(
  () => [props.note?.id, props.note?.contentMd] as const,
  ([id, markdown], old) => {
    if (!editor) return;
    if (id !== old?.[0] || markdown !== editor.getValue()) applyValue(markdown ?? '');
  },
);

onBeforeUnmount(() => {
  previewObserver?.disconnect();
  previewObserver = null;
  editor?.destroy();
  editor = null;
});
</script>

<template>
  <div ref="host" class="editor-host" />
</template>

<style scoped>
.editor-host {
  flex: 1;
  min-height: 0;
  /* Vditor 工具提示与悬浮菜单向上弹出，不能裁切 */
  overflow: visible;
  background: var(--sheet);
}
</style>

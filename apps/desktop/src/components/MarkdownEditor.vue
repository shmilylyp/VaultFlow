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

function applyValue(value: string): void {
  if (!editor) return;
  applyingExternalValue = true;
  editor.setValue(value, true);
  applyingExternalValue = false;
}

onMounted(() => {
  editor = new Vditor(host.value as HTMLElement, {
    value: props.note?.contentMd ?? '',
    mode: 'sv',
    theme: 'classic',
    // 资源由 vite.config.ts 从 vditor/dist 同步到本地，离线可用
    cdn: `${import.meta.env.BASE_URL}vditor`.replace(/\/$/, ''),
    height: '100%',
    minHeight: 320,
    placeholder: '开始记录…支持 Markdown、代码高亮与快捷键',
    cache: { enable: false },
    counter: { enable: true, type: 'markdown' },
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
  overflow: hidden;
  background: var(--sheet);
}
</style>

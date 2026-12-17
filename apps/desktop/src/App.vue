<script setup lang="ts">
import { ref } from 'vue';
import { ApiClient } from '@workbench/api-client';
import { renderBasic } from '@workbench/markdown-core';

const api = new ApiClient({ baseUrl: 'http://localhost:8080' });
const notes = ref<any[]>([]);
const content = ref('# 欢迎\n\n本地优先的智能笔记工作台。');
const status = ref('ready');

async function loadNotes() {
  try {
    status.value = 'loading';
    const res: any = await (api as any).listNotes?.() ?? { items: [] };
    notes.value = res.items ?? [];
    status.value = 'ready';
  } catch {
    status.value = 'offline';
  }
}
loadNotes();
</script>

<template>
  <main>
    <header>
      <h1>笔记工作台</h1>
      <span class="status">{{ status }}</span>
    </header>
    <section class="layout">
      <aside>
        <h3>笔记</h3>
        <ul>
          <li v-for="n in notes" :key="n.id">{{ n.title }}</li>
          <li v-if="!notes.length" class="muted">暂无笔记（后端未连接时显示离线）</li>
        </ul>
      </aside>
      <article>
        <textarea v-model="content" spellcheck="false" />
        <div class="preview" v-html="renderBasic(content)" />
      </article>
    </section>
  </main>
</template>

<style>
:root { font-family: -apple-system, 'Segoe UI', sans-serif; color: #1f2937; }
body { margin: 0; }
header { display: flex; align-items: center; gap: 12px; padding: 12px 20px; border-bottom: 1px solid #e5e7eb; }
header h1 { font-size: 18px; margin: 0; }
.status { font-size: 12px; color: #6b7280; }
.layout { display: flex; min-height: calc(100vh - 50px); }
aside { width: 240px; border-right: 1px solid #e5e7eb; padding: 12px; }
aside h3 { font-size: 14px; margin-top: 0; }
aside ul { list-style: none; padding: 0; font-size: 13px; }
aside li { padding: 6px 4px; }
.muted { color: #9ca3af; }
article { flex: 1; display: flex; }
article textarea, .preview { flex: 1; padding: 16px; border: 0; font-size: 14px; line-height: 1.6; outline: none; }
article textarea { resize: none; border-right: 1px solid #e5e7eb; }
.preview { background: #fafafa; }
</style>

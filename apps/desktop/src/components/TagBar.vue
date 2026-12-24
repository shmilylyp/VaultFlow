<script setup lang="ts">
const props = defineProps<{
  tags: { name: string; count: number }[];
  selectedTag: string | null;
  collapsed: boolean;
}>();

const emit = defineEmits<{
  'update:collapsed': [value: boolean];
  select: [name: string | null];
}>();
</script>

<template>
  <section class="tag-bar">
    <div class="section-title">
      <button
        class="title-toggle"
        :title="props.collapsed ? '展开标签' : '折叠标签'"
        @click="emit('update:collapsed', !props.collapsed)"
      >
        <svg class="fold-chevron" :class="{ folded: props.collapsed }" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M6 8l4 4 4-4" />
        </svg>
        <span class="eyebrow">TAGS · 标签</span>
      </button>
      <button
        v-if="selectedTag"
        class="clear-btn"
        @click="emit('select', null)"
      >清除筛选</button>
    </div>
    <div v-if="!props.collapsed" class="tag-list">
      <button
        v-for="tag in tags"
        :key="tag.name"
        class="tag-item"
        :class="{ active: selectedTag === tag.name }"
        @click="emit('select', selectedTag === tag.name ? null : tag.name)"
      >
        <span>#{{ tag.name }}</span>
        <span class="tag-count">{{ tag.count }}</span>
      </button>
      <div v-if="!tags.length" class="empty-hint">暂无标签</div>
    </div>
  </section>
</template>

<style scoped>
.tag-bar { padding: 14px 12px 16px; border-top: 1px solid var(--line); }
.section-title { display: flex; align-items: center; justify-content: space-between; padding: 0 4px 10px; }
.title-toggle {
  display: inline-flex; align-items: center; gap: 5px; padding: 0;
  border: 0; background: transparent; color: var(--ink-3); cursor: pointer;
  transition: color .16s ease;
}
.title-toggle:hover { color: var(--sea-deep); }
.fold-chevron { width: 13px; height: 13px; transition: transform .2s ease; }
.fold-chevron.folded { transform: rotate(-90deg); }
.clear-btn { border: 0; background: transparent; color: var(--sea); font-size: 10px; cursor: pointer; }
.clear-btn:hover { text-decoration: underline; }
.tag-list { display: flex; flex-wrap: wrap; gap: 6px; padding: 0 2px; }
.tag-item {
  display: inline-flex; align-items: center; gap: 5px; border: 1px solid #d4e8e9;
  border-radius: 20px; background: var(--sheet); color: var(--ink-2); font-size: 11px;
  padding: 3px 10px; cursor: pointer; transition: border-color .15s ease, background .15s ease, color .15s ease, transform .15s ease;
}
.tag-item:hover { border-color: var(--sea); color: var(--sea-deep); transform: translateY(-1px); }
.tag-item.active { background: linear-gradient(135deg, #3aa6b8, #2b90a3); border-color: transparent; color: #fff; box-shadow: 0 2px 8px rgba(43, 144, 163, .22); }
.tag-count { font-family: var(--font-mono); font-size: 9px; opacity: .7; }
.empty-hint { font-size: 11px; color: var(--ink-4); padding: 2px 4px; }
</style>

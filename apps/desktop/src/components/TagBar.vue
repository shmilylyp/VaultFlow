<script setup lang="ts">
defineProps<{
  tags: { name: string; count: number }[];
  selectedTag: string | null;
}>();

const emit = defineEmits<{
  select: [name: string | null];
}>();
</script>

<template>
  <section class="tag-bar">
    <div class="section-title">
      <span>标签</span>
      <button
        v-if="selectedTag"
        class="clear-btn"
        @click="emit('select', null)"
      >清除筛选</button>
    </div>
    <div class="tag-list">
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
.tag-bar { padding: 10px 8px; border-top: 1px solid #e5e7eb; }
.section-title {
  display: flex; align-items: center; justify-content: space-between;
  padding: 0 6px 6px; font-size: 12px; color: #6b7280; font-weight: 600;
}
.clear-btn { border: 0; background: transparent; color: #2563eb; font-size: 11px; cursor: pointer; }
.tag-list { display: flex; flex-wrap: wrap; gap: 5px; padding: 0 4px; }
.tag-item {
  display: inline-flex; align-items: center; gap: 5px; border: 1px solid #e5e7eb;
  border-radius: 12px; background: #fff; color: #4b5563; font-size: 11px;
  padding: 3px 8px; cursor: pointer;
}
.tag-item:hover { border-color: #93c5fd; }
.tag-item.active { background: #2563eb; border-color: #2563eb; color: #fff; }
.tag-count { opacity: 0.6; }
.empty-hint { font-size: 11px; color: #9ca3af; padding: 2px 4px; }
</style>

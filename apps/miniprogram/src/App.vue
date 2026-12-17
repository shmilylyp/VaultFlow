<script setup lang="ts">
// VaultFlow 小程序根组件（第 5 周）。页面路由由 pages.json 管理。
</script>

<template>
  <slot />
</template>

<style>
page {
  --vf-primary: #2563eb;
  --vf-bg: #f5f7fa;
  --vf-text: #1f2937;
  --vf-muted: #6b7280;
  background: var(--vf-bg);
  color: var(--vf-text);
  font-family: -apple-system, BlinkMacSystemFont, 'PingFang SC', 'Microsoft YaHei', sans-serif;
  font-size: 14px;
}
</style>

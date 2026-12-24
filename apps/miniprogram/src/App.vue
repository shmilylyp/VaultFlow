<script setup lang="ts">
// VaultFlow 移动端根组件。页面路由由 pages.json 管理。
// #ifdef H5
import { onMounted } from 'vue';
import { useSessionStore } from './stores/session';

onMounted(() => {
  void useSessionStore().restoreSession();
  // PWA 离线缓存：仅 HTTPS / localhost 注册，失败静默降级
  if ('serviceWorker' in navigator && (location.protocol === 'https:' || location.hostname === 'localhost')) {
    void navigator.serviceWorker.register('/sw.js').catch(() => {});
  }
});
// #endif
</script>

<template>
  <slot />
</template>

<style>
/* VaultFlow · 墨流 — Sea & Sky 清新设计系统（与桌面端同步） */
page {
  --vf-primary: #2b90a3;
  --vf-primary-deep: #1c6f82;
  --vf-primary-grad: linear-gradient(135deg, #3aa6b8 0%, #2b90a3 100%);
  --vf-sky: #5aa8d8;
  --vf-sky-soft: #e7f3fc;
  --vf-leaf: #4b9d72;
  --vf-leaf-soft: #e6f5ec;
  --vf-sea-soft: #e3f4f7;
  --vf-bg: #f1f9fd;
  --vf-sheet: #ffffff;
  --vf-soft: #f8fcfd;
  --vf-text: #1e3a46;
  --vf-muted: #7d9aa4;
  --vf-line: #d8e9ee;
  --vf-line-soft: #e9f3f6;
  --vf-danger: #c96a5b;
  --vf-danger-soft: #fff1ee;
  --vf-shadow: 0 2px 10px rgba(43, 144, 163, .06), 0 1px 2px rgba(30, 58, 70, .03);
  --vf-shadow-lg: 0 6px 20px rgba(43, 144, 163, .14);
  background: linear-gradient(180deg, #e6f4fc 0%, #f1f9fd 26%, #f7fbfd 100%);
  background-color: #f1f9fd;
  color: var(--vf-text);
  font-family: -apple-system, BlinkMacSystemFont, 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', sans-serif;
  font-size: 14px;
}
</style>

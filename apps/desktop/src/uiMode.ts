import { computed, ref } from 'vue';

/** 界面模式：simple 面向普通用户，advanced 面向开发者与自部署用户 */
export type UiMode = 'simple' | 'advanced';

const UI_MODE_KEY = 'vaultflow.uiMode.v1';

function loadUiMode(): UiMode {
  try { return localStorage.getItem(UI_MODE_KEY) === 'advanced' ? 'advanced' : 'simple'; }
  catch { return 'simple'; }
}

const uiMode = ref<UiMode>(loadUiMode());

export function useUiMode() {
  const isSimple = computed(() => uiMode.value === 'simple');
  const isAdvanced = computed(() => uiMode.value === 'advanced');
  function setUiMode(mode: UiMode): void {
    uiMode.value = mode;
    try { localStorage.setItem(UI_MODE_KEY, mode); } catch { /* 忽略存储受限 */ }
  }
  return { uiMode, isSimple, isAdvanced, setUiMode };
}

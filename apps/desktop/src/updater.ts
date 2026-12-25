/** Tauri 2 内置 updater：检测新版本、弹窗提示与一键更新；非 Tauri 环境返回 null。 */

export interface TauriUpdate {
  version: string;
  notes?: string | null;
  currentVersion: string;
  install: () => Promise<void>;
}

export function isTauriRuntime(): boolean {
  return typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window;
}

export async function checkTauriUpdate(): Promise<TauriUpdate | null> {
  if (!isTauriRuntime()) return null;
  try {
    const { check } = await import('@tauri-apps/plugin-updater');
    const update = await check();
    if (!update) return null;
    return {
      version: update.version,
      notes: update.body,
      currentVersion: update.currentVersion,
      install: async () => {
        await update.downloadAndInstall();
        window.location.reload();
      },
    };
  } catch {
    // 网络异常或 latest.json 未发布时静默降级到后端版本提示
    return null;
  }
}

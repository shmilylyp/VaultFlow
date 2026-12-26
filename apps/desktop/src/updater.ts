/** Tauri 2 内置 updater：启动检查、在线下载安装；非 Tauri 环境返回 null。 */

export interface TauriUpdate {
  version: string;
  notes?: string | null;
  currentVersion: string;
  install: (onProgress?: (downloaded: number, total: number | null) => void) => Promise<void>;
}

export function isTauriRuntime(): boolean {
  return typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window;
}

/** 不吞异常：由调用方展示检查失败与重试入口。 */
export async function checkTauriUpdate(): Promise<TauriUpdate | null> {
  if (!isTauriRuntime()) return null;
  if (!import.meta.env.VITE_UPDATE_MANIFEST_URL) return null;
  const { check } = await import('@tauri-apps/plugin-updater');
  const update = await check();
  if (!update) return null;
  return {
    version: update.version,
    notes: update.body,
    currentVersion: update.currentVersion,
    install: async (onProgress) => {
      let downloaded = 0;
      let contentLength: number | null = null;
      await update.downloadAndInstall((event) => {
        if (event.event === 'Started') {
          contentLength = event.data.contentLength ?? null;
        } else if (event.event === 'Progress') {
          downloaded += event.data.chunkLength;
          onProgress?.(downloaded, contentLength);
        }
      });
      // 安装完成：Tauri 通常会重启应用；若未重启则刷新前端兜底
      window.location.reload();
    },
  };
}

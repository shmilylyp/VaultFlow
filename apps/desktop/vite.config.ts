import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';
import { cpSync, existsSync, readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const desktopRoot = dirname(fileURLToPath(import.meta.url));
const rootVersion = JSON.parse(readFileSync(resolve(desktopRoot, '../../package.json'), 'utf8')).version as string;
const vditorDist = resolve(desktopRoot, 'node_modules/vditor/dist');
const vditorPublic = resolve(desktopRoot, 'public/vditor/dist');

/** Vditor 运行时会动态加载 lute/highlight 等脚本；同步到本地以支持离线桌面端。 */
function syncVditorAssets(): void {
  if (!existsSync(vditorDist)) return;
  for (const dir of ['js', 'images', 'css']) {
    const source = resolve(vditorDist, dir);
    if (existsSync(source)) cpSync(source, resolve(vditorPublic, dir), { recursive: true });
  }
}

export default defineConfig({
  base: './',
  define: { __VAULTFLOW_VERSION__: JSON.stringify(rootVersion) },
  plugins: [
    vue(),
    {
      name: 'sync-vditor-assets',
      buildStart: syncVditorAssets,
      configureServer() {
        syncVditorAssets();
      },
    },
  ],
  clearScreen: false,
  // 避免清空含大量 Vditor 静态资源的 dist 时触发沙箱删除超时
  build: { emptyOutDir: false },
  server: { port: 5173, strictPort: true },
});

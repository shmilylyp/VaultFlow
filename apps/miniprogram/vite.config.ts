import { defineConfig, loadEnv, type Plugin } from 'vite';
import uniPlugin from '@dcloudio/vite-plugin-uni';

// 插件为 CJS 导出，Vite 以 ESM 加载时 default 可能是包装对象，做一层兼容
const uni = ((uniPlugin as unknown) as { default?: typeof uniPlugin }).default ?? uniPlugin;

/**
 * uni 的 mp-weixin 构建会把 inputDir 之外的模块统一塞进 common/vendor.js。
 * 部分小程序预览运行时对 vendor.js 的 CJS 导出处理有兼容问题（new e.ApiClient 报
 * "ApiClient is not a constructor"），因此把 api-sdk 强制并入 api/client.js，
 * 让 ApiClient 与其构造处在同一个模块内。
 */
const keepApiSdkLocal: Plugin = {
  name: 'vf-keep-api-sdk-local',
  enforce: 'post',
  configResolved(resolved) {
    const output = resolved.build.rollupOptions.output;
    const outputs = Array.isArray(output) ? output : output ? [output] : [];
    for (const out of outputs) {
      const prev = out.manualChunks;
      if (typeof prev === 'function') {
        out.manualChunks = (id, ctx) => {
          if (id.replace(/\\/g, '/').includes('api-sdk/src/index.ts')) return 'api/client';
          return (prev as (id: string, ctx: unknown) => string | undefined)(id, ctx);
        };
      }
    }
  },
};

export default defineConfig(({ mode, command }) => ({
  base: (globalThis as unknown as { process?: { env?: Record<string, string | undefined> } }).process?.env?.VAULTFLOW_H5_BASE
    || loadEnv(mode, '.', 'VAULTFLOW_').VAULTFLOW_H5_BASE || (command === 'build' ? '/app/' : '/'),
  // PWA manifest / sw.js / 图标等都放在 public/，需显式声明（uni 插件默认改指 src/static）
  publicDir: 'public',
  plugins: [uni(), keepApiSdkLocal],
}));

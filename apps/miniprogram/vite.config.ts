import { defineConfig } from 'vite';
import uniPlugin from '@dcloudio/vite-plugin-uni';

// 插件为 CJS 导出，Vite 以 ESM 加载时 default 可能是包装对象，做一层兼容
const uni = ((uniPlugin as unknown) as { default?: typeof uniPlugin }).default ?? uniPlugin;

export default defineConfig({
  plugins: [uni()],
});

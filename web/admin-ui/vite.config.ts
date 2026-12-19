import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';

// 生产由内部 Nginx 同源托管 dist 并反代 /admin/**；开发环境把 /admin 与
// /actuator/health 代理到本机管理端口，避免浏览器直连 8081 与 CORS。
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    strictPort: true,
    proxy: {
      '/admin': {
        target: 'http://localhost:8081',
        changeOrigin: false,
      },
      '/actuator/health': {
        target: 'http://localhost:8081',
        changeOrigin: false,
      },
    },
  },
  build: {
    outDir: 'dist',
    sourcemap: false,
  },
  test: {
    environment: 'jsdom',
    // 只收集 src 下的 Vitest 用例；e2e/*.spec.ts 由 Playwright 单独运行
    include: ['src/**/*.test.{ts,tsx}'],
    setupFiles: ['./src/test/setup.ts'],
    server: { deps: { inline: ['msw'] } },
  },
});

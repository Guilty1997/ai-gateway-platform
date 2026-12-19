import { defineConfig, devices } from '@playwright/test';

// E2E 需先启动 admin-ui（或 Nginx 同源服务）与后端管理端口；可用 docker compose 起全栈。
export default defineConfig({
  testDir: './e2e',
  timeout: 30_000,
  use: {
    baseURL: process.env.ADMIN_UI_URL ?? 'http://localhost:5173',
    trace: 'retain-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
});

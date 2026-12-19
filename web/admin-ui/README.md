# AI 网关管理台（admin-ui）

平台内部管理控制台 SPA。React + TypeScript + Vite + Ant Design，**不是 Maven 模块**，与 SSO 登录页（Spring MVC/Thymeleaf，业务端口 8080）和终端用户聊天 UI 相互独立。完整设计见 `docs/详细设计文档.md` §17（仓库根目录）。

## 状态（P0 骨架）

- 已建：账号密码登录页（`/login`）、同源 Cookie Session 登录态（内存 store，无 localStorage/sessionStorage Token）、CSRF 头（非 GET 写请求带 `X-CSRF-Token`）、统一错误解析（业务 401 清空并回 `/login`）、路由与布局、应用管理示例页、其余页面占位、Vitest/Playwright 配置。
- 未建：P1/P2 各页面完整 CRUD 与筛选、OpenAPI 类型生成、前端 SBOM/许可证扫描脚本。
- 依赖通过 npm 安装（`package-lock.json` 锁定完整依赖树）；本机 Node 22 / npm 10。
- 已实测（2026-12-19）：`npm install` 生成 `package-lock.json`（360 包），`npm run typecheck` / `npm test`（3 文件 8 用例）/ `npm run build` / `npm run lint` 全部通过。TypeScript 锁 5.9.3，因 TS 7 与 `openapi-typescript`、`typescript-eslint` 的 peer 约束冲突；构建存在 AntD 相关 chunk 超过 500 kB 的非阻塞警告。

## 本地开发

```bash
npm install          # 生成 package-lock.json
npm run dev           # http://localhost:5173，/admin 与 /actuator/health 代理到 localhost:8081
npm run typecheck
npm test
npm run build         # 产出 dist/
npm run e2e           # 需先起后端管理端口（如 docker compose）
```

登录态由 `src/app/auth.ts` 单点管理：内存保存 `{userId, username, csrfToken}`，刷新后经 `GET /admin/auth/session` 恢复；**禁止**写 `localStorage`/`sessionStorage` 保存凭据；`src/api/client.ts` 对所有请求显式 `credentials: 'same-origin'`，非 GET 请求自动附 `X-CSRF-Token`，业务 401 清空登录态并跳 `/login`（登录接口自身 401 除外）。未来改 Admin BFF/OIDC 时只替换这两个文件。

## 页面与路由

| 路由 | 页面 | 状态 |
|---|---|---|
| `/login` | 管理员账号密码登录 | 已实现 |
| `/dashboard` | 总览 | 占位（P1/P2） |
| `/apps` | 应用管理（含一次性 Secret 弹窗） | 示例实现 |
| `/models` | 模型配置 + 连通性测试 | 占位（P1） |
| `/agents` | Agent 管理 | 占位（P1） |
| `/tools` | 工具启停 | 占位（P1） |
| `/invoke-logs` | 调用日志 | 占位（P2） |
| `/tool-invoke-logs` | 工具审计（crashSuspect 分组） | 占位（P2） |
| `/audit-logs` | 管理审计 | 占位（P2） |
| `/users` | 平台用户（只读） | 占位（P2） |
| `/system` | 系统信息 | 占位（P2） |

## 安全与部署

生产由内部 Nginx 同源托管 `dist/` 并反代 `/admin/**` → `http://gateway:8081`（配置见 `deploy/nginx/admin.conf`）：不开 CORS，管理端口只绑内网，CSP / Referrer-Policy / X-Content-Type-Options / frame-ancestors 均由 Nginx 设置。若需审计记录真实管理员 IP，将 Nginx 加入 `gateway.security.trusted-proxies` 并透传 `X-Forwarded-For`。

不在浏览器做 AI 对话调试或 HMAC 签名：业务 `app secret` 绝不进入前端 JS。若做管理端调试台，必须由后端持有 secret 并提供受管理员登录会话保护的流式接口。

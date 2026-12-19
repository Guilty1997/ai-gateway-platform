# 前端 React/TS 规范（web/admin-ui）

基线：**typescript-eslint recommended**、ESLint 10、**Prettier**（`.prettierrc.json`：`semi`、`singleQuote`、`printWidth: 120`、`trailingComma: all`）、**React Hooks 官方规则**。

## TypeScript
- 保持 `tsconfig.json` 严格模式；禁止 `any`，必须显式类型或用 `unknown` 后收窄
- 无未使用变量 / 参数（`noUnusedLocals` / `noUnusedParameters`）
- `verbatimModuleSyntax` 下类型导入用 `import type`
- API 类型以 openapi-typescript 生成的 `types.gen.ts` 为准，不手写重复类型

## 命名
- 组件：PascalCase 文件名 + 同名组件；Hook：`useXxx`
- 事件处理：`handleXxx` / `onXxx`；布尔型 prop / 状态：`isXxx` / `hasXxx`
- 常量：UPPER_SNAKE_CASE

## 组件与 Hooks（React 官方规则）
- Hook 只在组件顶层调用，不在条件 / 循环 / 嵌套函数中调用
- `useEffect` 依赖数组写全；不在 effect 内改状态造成无限循环
- props 用 TS 类型显式定义；列表渲染必须有稳定 `key`
- 状态不可变更新：不直接修改 state，生成新对象 / 新数组

## 格式化与检查（提交前必须通过）
- `npm run lint`、`npm run typecheck`、`npm run format`（prettier --write .）
- 不使用 `eslint-disable` / `@ts-ignore` 绕过；确需时注明理由并最小化范围

## 测试
- Vitest + Testing Library；测行为而非实现细节；网络用 MSW mock

## 安全
- 不硬编码密钥 / Token；敏感信息不写入日志或非必要持久化
- 请求统一走 `src/api/client.ts`（openapi-fetch），错误统一处理

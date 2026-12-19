---
name: coding-standards
description: 编写、修改或审核本仓库（Java/Spring Boot 后端 + React/TypeScript 前端）代码时，遵循并核验来自开源项目的代码规范；审核时按 references/review-checklist.md 逐项检查并输出违规点。
---

# 代码规范（开源项目基线）

本仓库前后端代码必须遵循以下开源规范。**写代码时遵守；审核代码时逐项核验并指出不符合项。**

## 适用范围
- 后端：Java 21 / Spring Boot 多模块（`gateway-*`）
- 前端：React 19 / TypeScript / Vite / Ant Design（`web/admin-ui`）

## 审核流程（Review）
1. 通读改动，对照 `references/review-checklist.md` 逐项核对。
2. 每发现一条违规，给出：**文件+行号、违反的规范条目、修改建议**。
3. 汇总输出"符合项 / 违规项"；违规项必须修复，或说明豁免理由。

## 规范来源（开源项目）
- 后端：Google Java Style Guide <https://google.github.io/styleguide/javaguide.html>、阿里巴巴 Java 开发手册 <https://github.com/alibaba/p3c>
- 前端：typescript-eslint recommended、ESLint、Prettier、React Hooks 官方规则 <https://react.dev/reference/rules>、Airbnb JavaScript Style <https://github.com/airbnb/javascript>
- 注释：Google Java Style §7 / Effective Java Item 56 / A Philosophy of Software Design / Clean Code / TSDoc（详见 `references/comments.md`）

## 详细规则（按需读取）
- `references/backend-java.md` —— 写/审后端 Java 代码时必读
- `references/frontend-react-ts.md` —— 写/审前端 React/TS 代码时必读
- `references/review-checklist.md` —— 代码审核时必读（勾选式清单）
- `references/comments.md` —— 写/审代码注释时必读（Java Javadoc 与前端 TSDoc）

## 底线（违反即不可通过审核）
- 密钥 / 密码 / Token 不得硬编码、不得打印或写入日志
- 不得捕获异常后静默吞掉（空 catch）
- 不得用 `any` / `eslint-disable` / `@ts-ignore` 绕过类型与检查
- 不提交生成物（`target/`、`dist/`、`node_modules/`）

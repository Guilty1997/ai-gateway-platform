# 代码审核清单

审核时逐项核对；违规项给出 **文件:行号 + 规范条目 + 修改建议**。

## 后端（Java）
- [ ] 命名规范：类 UpperCamelCase、方法/变量 lowerCamelCase、常量 UPPER_SNAKE_CASE
- [ ] 无魔法数字；无星号导入；无 Tab；行宽 ≤ 120；4 空格缩进
- [ ] import 顺序：自有 → 第三方 → java → static，组间空行
- [ ] 一个文件一个顶层类；`if/for/while` 均带花括号
- [ ] 公共类/方法有 Javadoc；业务错误用统一 ErrorCode + ApiException
- [ ] 注释有增量信息：解释「为什么 / 约束 / 不变量」，不复述代码；无增量即删（见 references/comments.md）
- [ ] 注释不写文档章节号引用（如「详细设计 §x」）；冻结的对外标识（如 approx-v1）只写版本名
- [ ] Javadoc 首行为摘要片段；`@param/@return/@throws` 顺序正确且非空
- [ ] 无冗余 / 误导 / 过期注释、无位置分隔条、无「by 某人」归属注释
- [ ] 无空 catch 吞异常；日志无明文密钥/密码/Token
- [ ] 测试 JUnit5，命名体现行为与预期，无外部依赖

## 前端（React/TS）
- [ ] 无 `any`、无未使用变量/参数；类型导入用 `import type`
- [ ] 组件/Hook 命名规范；Hook 只在顶层调用，依赖数组写全
- [ ] 状态不可变更新；列表有稳定 `key`
- [ ] `npm run lint` / `npm run format` / `npm run typecheck` 通过
- [ ] 无 `eslint-disable` / `@ts-ignore` 滥用
- [ ] 无硬编码密钥/Token；API 统一走 `client.ts`

## 通用
- [ ] 无大段复制粘贴的重复代码
- [ ] 不提交生成物（`target/`、`dist/`、`node_modules/`）
- [ ] 无遗留 TODO / FIXME / 调试输出（正式代码中的 `console.log`）；TODO 格式统一 `TODO: <链接> - <具体事件/日期>`
- [ ] 提交信息清晰，改动与需求一致

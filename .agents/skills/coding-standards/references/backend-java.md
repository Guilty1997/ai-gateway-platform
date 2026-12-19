# 后端 Java 规范（gateway-*）

基线：**Google Java Style Guide** + **阿里巴巴 Java 开发手册**。
本项目约定 4 空格缩进、120 列行宽、K&R 花括号（与现有代码一致，偏离 Google 默认的 2 空格 / 100 列，属于团队约定）。

## 命名
- 类 / 接口 / 枚举 / 记录：UpperCamelCase；枚举常量：UPPER_SNAKE_CASE
- 方法 / 字段 / 局部变量 / 参数：lowerCamelCase；非静态成员禁止下划线
- 常量：UPPER_SNAKE_CASE；魔法数字用命名常量替代
- 测试方法：描述性驼峰，可用下划线分隔语义（如 `createsInitialAdminWhenTableEmpty`）
- 包名全小写：`com.aigw.gateway.*`

## 格式
- 4 空格缩进，禁止 Tab；行宽 ≤ 120
- import 顺序：自有(`com.aigw`) → 第三方(`org.*` 等) → `java/javax` → `static`，组间空行、组内字母序
- 禁止星号导入；一个文件只放一个顶层类
- `if / for / while / else` 必须使用花括号；左花括号同行（EOL 风格）

## 结构与注释
- 类成员顺序：常量 → 静态字段 → 实例字段 → 构造器 → 方法
- 对外公共类 / 方法写 Javadoc；`@param / @return / @throws` 顺序固定；注释解释"为什么"而非"是什么"
- 注释完整规范见 `references/comments.md`（对齐 Google §7 / Effective Java Item 56 / APoSD Ch.10 / Clean Code Ch.4）：
  - 公共类 / 方法 Javadoc 首行为摘要片段（短语，非完整句）；块标签顺序 `@param → @return → @throws → @deprecated` 且不得为空
  - 复杂私有方法 / 字段写行内注释说明意图与不变量
  - **注释不写文档章节号引用**（如「详细设计 §x」）：需要表达「为什么 / 约束」直接写在注释里；冻结的对外标识（如 approx-v1）只写版本名
- 不使用过时写法：无参构造器缺省、String 拼接用 `+` 在循环内等

## 异常与日志
- 业务错误走统一错误码（`com.aigw.gateway.core.error.ErrorCode`）+ `ApiException`，不散抛裸异常
- 不允许空 catch / 吞异常；日志使用 slf4j 占位符 `{}`
- 日志不得包含密码、Token、完整密钥；级别：正常流程 info、可预期失败 warn、异常 error

## 测试
- JUnit 5；一个用例验证一个行为，命名体现场景与预期
- 不依赖真实外部 IO，用 Fake / 桩替代（仓库已有此惯例）

## 安全
- 密码哈希存储 + 常量时间比较；登录失败统一错误信息，不区分"用户不存在 / 密码错误"
- 不打印、不落库明文密钥

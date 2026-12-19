# 代码注释规范（Code Comments）

基线：**Google Java Style §7 Javadoc**、**Effective Java Item 56**、**A Philosophy of Software Design（Ousterhout）第 10 章**、**Clean Code（Robert C. Martin）第 4 章**、**TSDoc**。
本仓库**写代码时遵守；审核时按本文件逐条核验**。

## 1. 核心原则
1. 注释解释「为什么」和「约束 / 不变量」，不解释「是什么」——代码本身就是"是什么"。
2. 每条注释必须有增量信息：删掉它读者会吃亏才写，否则不写。
3. 注释靠近它描述的代码，随代码一起修改；注释过时比没有注释更糟。
4. 优先用命名 / 提取方法 / 类型表达，注释兜底。
5. 注释不写文档章节号引用（如"详细设计 §x"）：章节号随文档漂移、对读者无增量信息；需要表达"为什么"就在注释里直接写清楚。仅对"冻结的契约/算法版本号"这类必须对外一致的标识（如 approx-v1）在注释中给出版本名，不写章节号。

## 2. 不写文档章节号引用（本项目常见问题）
- 注释里不写「详细设计 §x」这类章节引用：编号随文档漂移、读者无从理解、也没有增量信息。
- 正确做法：把「为什么 / 约束 / 行为」直接写进注释；确需对外一致的冻结标识（算法/契约版本）只写版本名（如 approx-v1），不写章节号。

坏：
```java
/** 近似 token 估算器，公式冻结为 approx-v1（详细设计 §7.5）。 */
```
好：
```java
/**
 * 近似 token 估算器（版本 approx-v1，对外契约标识，勿改）。
 *
 * <p>为什么这样估：真实 tokenizer 需引入第三方 SDK，P1 只需可复现、可测试的近似值用于预算与配额；
 * 公式冻结后不得修改（避免同一请求前后估算不一致），精度校准只能新增 approx-v2。
 *
 * <p>规则（可复现）：CJK/全角 1 token/字，其余 4 字符/token 向上取整；空文本 0，非空列表合计至少 1。
 */
```

## 3. Java（Javadoc）
### 何时必须写
- 所有 `public/protected` 类、方法、字段、record component（Google §7.3）
- 例外：`getFoo()` 这类"除了返回 foo 无话可说"的自解释成员可省略
- 复杂私有方法 / 字段：写行内注释说明意图与不变量

### 写什么（Effective Java / Ousterhout）
- 契约：前置条件（非法输入 → @throws）、后置条件、副作用、线程安全
- 不变量：如"公式冻结不可改""latch 所有终止路径最多释放一次"
- 设计决策与权衡：为什么选 A 不选 B
- `@param` 描述含义与约束；`@return` 描述返回值；`@throws` 描述何时抛，三者顺序固定且不得为空描述

### 格式（Google §7.1 / §7.2）
- `/** ... */` 块注释；4 空格缩进；行宽 ≤ 120
- 段落间空一行（仅含 `*`），第二段起首词前加 `<p>`（无空格）
- 首行是**摘要片段**（名词 / 动词短语，非完整句，但按完整句大写 + 标点）；不写 `@return 客户 ID`，写 `Returns the customer ID.`
- 块标签顺序：`@param → @return → @throws → @deprecated`

### 不写什么（Clean Code 坏注释清单）
- ❌ 冗余：`i++; // 增加 1`
- ❌ 喃喃自语：`// 这里有点复杂`
- ❌ 误导 / 过期注释
- ❌ 位置分隔条：`// ---- 私有方法区 ----`
- ❌ 归属注释：`// by zhang`、`// TODO: username - ...`
- ❌ 每个方法复制套话的模板注释

### TODO（Google §4.8.6.2）
- 格式：`TODO: <链接/issue> - <具体事件或日期>`，如 `TODO: <issue-url> - 移除于所有客户端支持 XML 后`
- 不写"以后再说 / 归属某人"

## 4. React / TypeScript（TSDoc）
- 对外组件 / 复杂 Hook 用 `/** ... */`（TSDoc），说明 props 语义约束、副作用、调用时机
- 类型即文档，不解释类型本身；解释"为什么这样传"、浏览器兼容坑、状态同步时序
- 复杂 `useEffect` 注释依赖意图与 cleanup 原因
- 不写 `@ts-ignore` / `eslint-disable` 豁免注释（项目禁止）

## 5. 好 / 坏示例
| 类别 | 坏 | 好 |
|---|---|---|
| 文档引用 | `/** 登录失败锁定，见 §6.5 */` | `/** 连续失败达阈值锁定 ip\|username 防暴力破解；窗口从最近失败起算（Caffeine expireAfterWrite 刷新）。 */` |
| 冗余 | `// 缓存 body` + setAttribute(...) | 不写；真要写：`// 签名校验与 Controller 解析共用同一份原始字节，避免二次读取不一致` |
| 契约 | `/** 校验签名 */` | `/** 验签通过后才消耗 nonce，避免未授权请求占用缓存；重复 nonce 抛 40104。 */` |
| 不变量 | `/** 聚合工具调用 */` | `/** OpenAI 增量中 id 只在首帧出现；以 call.id 为 key（LinkedHashMap 保序），null 帧归并最近 accumulator，避免 hashCode 碰撞。 */` |

## 规范来源
- Google Java Style Guide §7 Javadoc: https://google.github.io/styleguide/javaguide.html#s7-javadoc
- Effective Java（Bloch）Item 56
- A Philosophy of Software Design（Ousterhout）Ch.10
- Clean Code（Martin）Ch.4
- TSDoc: https://tsdoc.org

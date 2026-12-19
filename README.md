# AI 网关平台（ai-gateway-platform）

多模块模块化单体（JDK 21 / Spring Boot 4.2.0 / Spring AI 2.1.0 / PostgreSQL / Spring JDBC `JdbcClient`），当前处于 **P0 骨架** 阶段（可启动空壳，业务能力在后续阶段按详细设计 §15.1 落地）。

## 文档

- `docs/需求文档.md`（v0.9 定稿）
- `docs/详细设计文档.md`（v2.7，含 §17 前端管理台 SPA）
- `docs/版本前置验证.md`（P0-0 技术验证记录）

## 模块（顶层 8 个入口 / 14 个子工程 + 根工程）

采用家族聚合 POM：只对 `model`、`tool`、`chat` 做归整，`common` 已并入 `core`，其余保持单模块。家族 POM 只做聚合，不写业务依赖。

| 顶层模块 | 职责 |
|---|---|
| `gateway-core/` | 单 jar（已吸收原 `gateway-common`）：错误码/配置与启动校验/ID/JSON（Jackson 3）/指标名 + 领域模型、端口与 SPI（不含 Web/JDBC/Spring AI） |
| `gateway-model/` | 聚合 POM：`gateway-model-core/`（模型接入抽象、预算、token/usage）+ `gateway-model-springai/`（唯一 Spring AI 落点） |
| `gateway-tool/` | 聚合 POM：`gateway-tool-api/`（`@AiTool`/`@AiToolParam`/`ToolContext`，零第三方依赖）+ `gateway-tool-runtime/`（扫描/注册/执行） |
| `gateway-chat/` | 聚合 POM：`gateway-chat-runtime/`（编排/幂等/SSE/工具循环）+ `gateway-chat-conversation/`（会话/消息/历史/锁） |
| `gateway-auth` / `gateway-audit` | 安全边界 / 审计与清理（单模块） |
| `gateway-infra` | JDBC/缓存/加密等端口实现（单模块） |
| `gateway-boot` | 唯一可执行 jar：Web 接入、管理端口、装配、Flyway 迁移、配置；唯一装配 `gateway-model-springai` |

局部构建（已实测）：`mvn -B -ntp -pl gateway-model/gateway-model-core,gateway-model/gateway-model-springai -am test`。`-pl gateway-model` 不会自动包含子模块；`mvn -f gateway-model/pom.xml test` 需先 `mvn install`（否则 `gateway-core` 不在 reactor，依赖解析失败）。

## 前端管理台（非 Maven 工程）

`web/admin-ui/` 是独立的 React + TypeScript + Vite + Ant Design SPA（内部管理控制台），`deploy/nginx/admin.conf` 提供同源反代与安全头；两者都不进入 Maven reactor，后端 `mvn verify` 不受影响。SSO 登录页继续由 Spring MVC/Thymeleaf 在业务端口提供，不合并进 SPA。详见 `docs/详细设计文档.md` §17。

当前为 P0 骨架：解锁页、内存 Token 客户端、统一错误解析、路由与布局、11 个页面占位已建；P1/P2 随管理 API 与审计接口填充。Token 只放内存（可选 sessionStorage），不进构建产物/localStorage/URL/日志；管理台仅内网 HTTPS 访问。

```bash
cd web/admin-ui
npm install          # 生成 package-lock.json，锁定完整依赖树
npm run dev           # 开发：/admin 代理到 http://localhost:8081
npm run build         # 产出 dist/，由内部 Nginx 托管
npm test              # Vitest + RTL + MSW
npm run e2e           # Playwright（需先起 docker compose）
```

> 本机 Node 22 / npm 10，直接 `npm install` 即可，无需 corepack；`package.json` 精确锁定直接依赖版本，`package-lock.json` 锁定完整依赖树。

## 构建与测试

```bash
mvn -B -ntp verify
```

`verify` 阶段依次执行：Enforcer（JDK/Maven 与各模块依赖禁用规则）→ 单元测试 → ArchUnit 模块边界测试 → Spring Boot 冒烟与版本验证测试 → CycloneDX 聚合 SBOM → `tools/license_audit.py` 许可证白名单审计 → `gateway-boot/target/ai-gateway-platform.jar` 打包。

> 许可证审计需要 Python 3（默认 `python3`；Windows 可加 `-Dlicense.audit.python=python`）。

## 本地启动

### 方式 A：仅 Docker 起数据库，应用在宿主机运行（推荐开发调试）

适合边改代码边调试：容器只跑 PostgreSQL，Spring Boot 直接在 IDE / 命令行跑，改代码无需重建镜像。

```bash
cp .env.example .env      # 首次；按注释填入真实密钥，或直接用自动生成的强随机值
source .env               # 把密钥注入当前 shell（应用启动需要）

docker compose -f docker-compose.dev.yml up -d       # 仅起 PostgreSQL，绑定 127.0.0.1:5432
docker compose -f docker-compose.dev.yml logs -f postgres   # 查看日志
```

此时 `application.yml` 的默认 `jdbc:postgresql://localhost:5432/ai_gateway` 即可连上，无需额外配置。表结构由 Flyway 在应用启动时自动迁移。

```bash
# 启动应用（三种方式任选）
mvn -B -ntp -pl gateway-boot -am package -DskipTests && java -jar gateway-boot/target/ai-gateway-platform.jar
# 或（聚合根下直接 spring-boot:run 找不到主类，须用 -f 指定子模块）：
#   mvn -B -ntp -f gateway-boot/pom.xml spring-boot:run
# 或在 IDE 直接运行 com.aigw.gateway.boot.AiGatewayApplication
```

验证数据库：

```bash
docker compose -f docker-compose.dev.yml exec postgres psql -U ai_gateway -d ai_gateway -c '\dt'
```

停止 / 清理（`-v` 会删除数据卷，谨慎）：

```bash
docker compose -f docker-compose.dev.yml down        # 停容器，保留数据
docker compose -f docker-compose.dev.yml down -v     # 停容器并删除数据卷
```

### 方式 B：Docker 全链路（数据库 + 网关应用）

适合验证容器化部署。需要先构建 jar，再由 `Dockerfile` 打成镜像。

```bash
mvn -B -ntp verify        # 产出 gateway-boot/target/ai-gateway-platform.jar
cp .env.example .env      # 首次；填入真实密钥
docker compose up --build
```

> 该方式使用根 `docker-compose.yml`（project name 为 `ai-gateway-platform`），与方式 A 的 `ai-gateway-dev` 卷/容器相互隔离，可同时存在；但两者都绑定宿主机 `5432`，同时运行会端口冲突，需二选一或改端口。

- 业务端口 `8080`：`/actuator/**` 与 `/admin/**` 一律 404。
- 管理端口 `8081`（默认仅绑定 `127.0.0.1`）：`/actuator/health`、`/actuator/health/liveness`、`/actuator/health/readiness`、`/actuator/info`、`/actuator/prometheus`、`/admin/**`。
- 直接运行 jar：`java -jar gateway-boot/target/ai-gateway-platform.jar`。

### 必备环境变量

`GATEWAY_ADMIN_TOKEN`（≥32 字符）、`GATEWAY_MASTER_KEY`（Base64 编码的 32 字节）为启动强校验项，缺失或格式不对应用将拒绝启动；数据库通过 `GATEWAY_DB_URL` / `GATEWAY_DB_USER` / `GATEWAY_DB_PASSWORD` 配置。生成方式见 `.env.example` 注释。

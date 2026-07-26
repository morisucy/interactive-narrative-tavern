# Interactive Narrative Tavern

交互式叙事 RPG。当前产品后端是 Java 21 + Spring Boot modular monolith；Player Web 和 Admin Console 通过 `/api/v1` 使用同一个 Java API。

## 当前架构

- `apps/server-java`：唯一产品后端和数据库迁移入口
- `apps/web`：Player Web
- `apps/admin`：Admin Console
- `packages/api-client`：由 Java OpenAPI 生成的共享客户端类型
- `infra/docker-compose.yml`：PostgreSQL、Redis、MinIO 和可选 pgAdmin
- `apps/api`：冻结的 NestJS 历史参考，不是本地运行、生产 Compose 或回滚目标；CI 中遗留的 NestJS 校验和镜像任务仍待 Issue 22 清理
- `prisma`：legacy baseline 参考；当前 schema 由 Java Flyway migration 管理

核心约束见 [CONTEXT.md](CONTEXT.md) 和 [docs/adr](docs/adr)。当前进度与阻断项见 [系统重新评估与执行纠偏计划](docs/analysis/2026-07-20-system-reassessment-and-recovery-plan.md)。面向普通用户的客户端使用说明（启动、注册登录、内置账号、游玩流程）见 [使用指南](docs/user-guide.md)。

## 环境要求

- Java 21
- Node.js `^20.19.0` 或 `>=22.12.0`
- npm
- Docker Desktop 或兼容 Docker 环境
- Chrome（仅真实浏览器 E2E 需要）

## 一键启动本地栈

首次使用先创建本地配置：

```bash
cp config/local-stack.env.example config/local-stack.env
```

启动：

```bash
npm run stack:deploy
```

该命令会：

1. 从 `config/local-stack.env` 渲染 Java、基础设施和 runtime 配置；Web 代理在启动时注入，Admin 使用其 Vite 代理配置。
2. 运行约两至三秒的 P0 脚本门禁，先拦截部署、smoke、DeepSeek runner 和 legacy replay 的已知回归。
3. 启动 PostgreSQL、Redis、MinIO，以及按配置启用的 pgAdmin/Mailpit。
4. 执行一次 MinIO bucket 初始化。
5. 打包并启动 Java API、Player Web 和 Admin Console。
6. 等待 `/actuator/health/readiness`，确保 Flyway、官方 World 导入和本地 fixture 已完成。
7. 默认执行 P0 smoke，验证 Admin/Player 登录、10 个官方 World 和 Admin 核心查询。

`intavern-minio-init` 成功后显示 `Exited (0)` 是预期行为；它是一次性 bucket 初始化任务，不是常驻服务。

常用命令：

```bash
npm run stack:status
npm run stack:stop
npm run infra:up
npm run infra:down
npm run infra:logs
```

## 本地地址

| 服务 | 地址 |
| --- | --- |
| Player Web | `http://127.0.0.1:5173` |
| Admin Console | `http://127.0.0.1:5174/admin/` |
| Java API | `http://127.0.0.1:3100` |
| Java health | `http://127.0.0.1:3100/api/health` |
| Java readiness | `http://127.0.0.1:3100/actuator/health/readiness` |
| MinIO API / Console | `http://127.0.0.1:9000` / `http://127.0.0.1:9001` |
| pgAdmin | `http://127.0.0.1:5050` |
| Mailpit（可选） | `http://127.0.0.1:8025`，SMTP `127.0.0.1:1025` |

本地 fixture 账号：

| 身份 | 邮箱 | 密码 |
| --- | --- | --- |
| 管理员 | `admin@example.com` | `Admin123456!` |
| 测试玩家 | `tester@example.com` | `Tester123456!` |
| 普通玩家 | `user@example.com` | `User123456!` |

这些凭据仅用于 local/test fixture，不是生产凭据。pgAdmin 默认密码是另一套本地工具凭据，详见 [本地开发审计](docs/analysis/2026-07-20-local-development-audit.md)。

本地验证真实邮件流程时，在忽略提交的 `config/local-stack.env` 中设置：

```dotenv
ENABLE_MAILPIT=true
INTAVERN_MAIL_ENABLED=true
INTAVERN_EMAIL_VERIFICATION_BYPASS=false
```

重新执行 `npm run stack:deploy` 后，注册验证和密码重置邮件会进入 Mailpit，
可在 `http://127.0.0.1:8025` 打开链接。默认仍关闭 SMTP 并启用本地验证绕过；
生产环境不包含 Mailpit，必须显式配置真实 SMTP 和 HTTPS `FRONTEND_URL`。

验证邮件和密码重置邮件会把恢复投递所需的最小载荷加密后写入持久化 Job。
`config/local-stack.env.example` 中的 `local-v1` key 是公开的本地开发值，只能用于
local/test profile。production、prod 和 staging 即使暂时设置
`INTAVERN_MAIL_ENABLED=false`，也必须通过部署 Secret 显式提供：

```dotenv
INTAVERN_MAIL_PAYLOAD_ACTIVE_KEY_ID=prod-rotation-id
INTAVERN_MAIL_PAYLOAD_ENCRYPTION_KEYS=prod-rotation-id:<base64-encoded-32-byte-key>
```

可用 `openssl rand -base64 32` 生成 32-byte key，并只保存到 Secret Manager 或部署
环境，不要写入仓库。每项格式固定为 `key-id:key`；轮换时先把新旧 key 以逗号分隔
同时配置，并把 active id 指向新 key。数据库中由旧 key 加密的可恢复 payload
处理、过期并清理至 0 条之前，不能移除旧 key。生产门禁会拒绝缺失、非法、active
id 不存在、重复 key id，以及公开的 `local-v1` id 或 key material。

需要验证失败处理时，可在 Admin Test Console 激活 `MAIL_TRANSIENT_FAILURE`、
`MAIL_PERMANENT_FAILURE` 或 `MAIL_INDETERMINATE`，scope 使用 `account:<id>`
或 `global`。精确 Account scope 优先于 global；匹配后只生效一次，未命中的场景
会在 TTL 到期后自动失效。这些场景受 local/test profile 和 Test Console 开关双重
门禁，生产环境不可用。Mailpit 仍独立负责捕获本地邮件，不由 Test Console 启停。

## 日常开发

只开发 Player Web：

```bash
npm run dev
```

只开发 Admin Console：

```bash
npm run dev:admin
```

前后端联调建议先运行一次 `npm run stack:deploy`。如果需要切换为前台调试，先停止应用进程但保留 Docker 基础设施，再分别启动 Java、Player Web 和 Admin：

```bash
bash scripts/stack-stop-apps.sh config/local-stack.env
bash scripts/render-stack-config.sh config/local-stack.env
cd apps/server-java
set -a
source .env
set +a
mvn spring-boot:run
```

另开两个终端运行 `npm run dev` 和 `npm run dev:admin`。

不要用 `npm run dev:api` 启动产品后端；该命令仍指向冻结的 NestJS 参考实现。

## 快速质量门禁

脚本级 P0 回归约两至三秒，不访问真实 DeepSeek，也不修改当前数据库：

```bash
npm run test:p0:unit
```

它覆盖：

- stack readiness 竞态和有界 HTTP 等待
- P0 smoke 凭据重定向与 Authentication Session 清理
- DeepSeek 短旅程的假服务、revision 所有权和清理边界
- legacy replay 的隔离约束
- Admin real-E2E runner 的安全与超时边界

其他门禁：

```bash
mvn -f apps/server-java/pom.xml verify
npm test --prefix apps/admin
npm run build --prefix apps/admin
npm run openapi:check
npm run test:e2e:admin:real:reuse
npm run test:p0:legacy-db-replay
```

`test:e2e:admin:real:reuse` 要求 Java API 和 Admin Console 已经运行；完整栈可直接使用 `npm run stack:deploy` 启动。

`npm test` 会先运行快速 P0 脚本门禁，再执行 cutover 与 Player Web 测试。本地部署也默认先运行同一门禁；只有明确排查门禁自身时才应在 `config/local-stack.env` 设置 `RUN_P0_UNIT_GATE=false`。

## DeepSeek P0 短旅程

该旅程只用于验证真实 Provider 的连通性和 Java 生成链路，不评估内容质量。它使用官方 `NEON_ABYSS` World 以及合成 Character/测试输入，依次验证 Opening、Choice、FreeText 和 Usage。runner 已实现请求失败后的显式取消与清理编排，但真实 Provider 下的取消和失败恢复仍需使用新 Key 验收。

默认命令是惰性的：

```bash
npm run test:p0:deepseek
# {"status":"NOT_RUN"}
```

准备好新 DeepSeek Key 后，在已启动的本地栈上显式执行：

```bash
read -rs DEEPSEEK_API_KEY
export DEEPSEEK_API_KEY
DEEPSEEK_P0_EXECUTE=true npm run test:p0:deepseek
unset DEEPSEEK_API_KEY
```

安全边界：

- 本地 API 必须是 loopback HTTP origin，Provider 必须是 `https://api.deepseek.com`。
- 默认模型是 `deepseek-chat`，Key 只提交给本地 Java Test Console，服务端只保存在进程内存。
- 临时 Provider 使用测试账号精确 scope、900 秒 TTL 和 revision compare-and-set；runner 在 PUT 前预声明唯一 revision，服务端会阻止已取消或已使用 revision 再次激活，清理不会删除并发替换的新 revision。
- runner 在创建前预声明 Adventure UUID 和三条 command ID；Draft 创建响应丢失时会按 UUID 有界恢复。默认请求超时为 110 秒，覆盖两次 10 秒连接加 30 秒响应预算，并保留 30 秒收敛余量。
- 所有客户端请求拒绝 HTTP redirect；生成请求失败时先按预生成的 command ID 将 Attempt 取消到终态，再清理 Provider 和 Authentication Session。无法确认 Attempt 终态时会延后凭据和 Authentication Session 清理并明确报错，避免仍运行的 Attempt 使用已删除配置。
- 成功输出只记录状态、字数和 token 数，不输出 Key、Prompt 或模型原文。
- 旅程要求 20-120 字中文 narrative 和恰好一个 2-20 字中文选项。

不要从 Git 历史恢复旧 Key；历史中出现过的 Key 应视为已泄露并轮换。

## 数据库与迁移

- Flyway migration 位于 `apps/server-java/src/main/resources/db/migration`。
- 当前本地 Java 启动会自动 validate/migrate。
- legacy Prisma baseline 的隔离重放使用唯一临时 PostgreSQL，不读取当前 `intavern-postgres`：

```bash
npm run test:p0:legacy-db-replay
```

证据边界与运行说明见 [legacy 数据库重放](docs/migration/legacy-database-replay.md)。

## 关键文档

- [领域上下文](CONTEXT.md)
- [Java 后端重建 PRD](.scratch/java-backend-rebuild/PRD.md)
- [系统重新评估与执行纠偏计划](docs/analysis/2026-07-20-system-reassessment-and-recovery-plan.md)
- [本地开发审计](docs/analysis/2026-07-20-local-development-audit.md)
- [legacy 数据库重放](docs/migration/legacy-database-replay.md)
- [架构决策记录](docs/adr)

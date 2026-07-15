# 项目现状与差距分析

日期：2026-07-16

分支：`feature-backend-service-20260623`

基线提交：`c371ad5 feat(java): rebuild user and admin APIs`

本文记录 Java 重建计划定稿前的代码事实。它描述“当前已经存在什么”和“距离目标还缺什么”，不把 ADR 中的目标设计误写成已实现能力。

## 结论

Interactive Narrative Tavern 目前是一个成熟度不均衡的单仓库项目：

- Player Web 已经具备完整的交互式叙事原型体验，但 Adventure 状态、模型配置、Prompt、Event 和 Ending 仍大量由浏览器控制。
- NestJS 后端覆盖认证、存档、生成、配额、World、上传、审计和运维占位，是迁移时最完整的行为参考，但其旧概念和旧接口不是 Java 的兼容目标。
- Java 后端已经完成 Spring Boot、Flyway、MyBatis Plus、Sa-Token、认证、Account/用户资料、部分 Admin 和健康检查基础，但尚未实现可玩的 Adventure 主链路。
- 数据库保留了较完整的商业化骨架，但同时存在旧 `User.role`、重复 `UserQuota`、旧 `GameSession` 语言、可变配置和生产 seed 默认账号等目标模型冲突。
- 本地栈默认选择 Java，却仍保留 NestJS 运行分支并生成 Nest 环境文件；这属于迁移中间态，不是完成切换。
- 当前 Web 和 Admin 可以构建；Java 测试基线不全绿，真实 PostgreSQL/Flyway 测试默认跳过。

因此，项目不是“从零开始重写”，也不是“只差几个 Java Controller”。真正的工作是把已有产品原型收敛为 Java 权威、可恢复、可审计的领域系统，并以第一条完整玩家链路尽早切换运行时。

## 仓库构成

| 区域 | 当前技术与规模信号 | 当前角色 |
| --- | --- | --- |
| 根 Player Web | React 19、Vite 8、Zustand；`useGameStore.ts` 815 行，`GameplayView.tsx` 888 行 | 活跃玩家原型 |
| `apps/admin` | React 18、React Router；6 个简单页面 | 管理端骨架 |
| `apps/api` | NestJS，认证、会话、LLM、配额、World、上传、审计、Ops 等模块 | 冻结的行为参考和临时运行时 |
| `apps/server-java` | Java 21、Spring Boot 3.3.5、Flyway、MyBatis Plus、Sa-Token | 唯一新开发后端目标 |
| PostgreSQL schema | 799 行 Prisma schema；27 个 model，多个商业化枚举 | 当前持久化基线 |
| Java Flyway | V1 896 行，V2 seed 230 行 | Java 已接管的迁移起点 |
| 本地运行 | Bash + Docker Compose + Vite + Java/Nest runtime switch | 迁移中间态 |

## Player Web

### 已有能力

- 登录壳、世界选择、角色创建、生成开场、Choice、FreeText、历史记录、结束页和自定义 World 流程已经形成连贯体验。
- 页面已经使用部分响应式断点，并具备动效、降级提示和本地持久化。
- 已有 API、认证、存档和 SSE 客户端雏形，可作为生成 OpenAPI 客户端迁移的消费端参考。
- 已处理 `prefers-reduced-motion`，并有基础移动 viewport。

### 主要差距

- 浏览器仍组装 Prompt、持有 Provider/模型/API 配置并直接调用 Ollama、LM Studio 或云端兼容接口。
- Zustand 同时承担服务端数据、领域状态和 UI 状态，无法明确处理失效、重试、并发和恢复。
- Adventure 属性、Choice impact、随机 Event、Ending 和部分 New Game Plus 行为仍由客户端决定。
- 本地 fallback narrative 会在生成失败时继续推进表现层，和“失败不产生 Turn”的目标冲突。
- 没有 Java OpenAPI 生成客户端，接口路径和响应形状由手写 TypeScript 维护。
- 移动端只是局部适配：Gameplay 使用 `h-screen` 和固定浮层，设置窗口依赖桌面拖拽，尚未系统处理 `100dvh`、safe area、虚拟键盘、横屏和触控目标。
- 构建产物主 chunk 约 520 kB，Vite 已给出代码拆分警告。

## Admin Console

### 已有能力

- 独立应用、登录门、路由、固定侧栏和用户/会话/流水线/版本/部署页面骨架已经存在。
- 简单表格和 API 服务可用于验证 Java Admin 合同。

### 主要差距

- 当前信息架构仍以 `Users`、`Sessions`、`Pipelines`、`Releases`、`Deployments` 为中心，不符合任务型工作区设计。
- Pipeline、Release 和 Deployment 页面暗示 Admin 自己执行外部运维操作，和 Jenkins 所有权边界冲突。
- `Sessions` 混淆 Authentication Session 与 Adventure。
- 侧栏固定 224px，Dashboard 固定三列，移动端尚不可用。
- 没有按 Permission、Role 和 Client Application 生成菜单及按钮门禁。
- 缺少 Account 支持、配额、World 治理、生成治理、审计、只读运维入口和 Test Console。

## NestJS 参考后端

### 值得保留的行为资产

- 认证注册、登录、refresh、logout、当前能力载荷。
- 存档创建、查询、Turn、结束、删除和同步/流式生成。
- LLM 兼容调用、并发限制、熔断、请求日志和基础解析。
- 配额检查、World Template、自定义上传、MinIO、审计和健康检查。
- Admin 与 Ops Console 的响应形状及 smoke 脚本。

### 不应复制的设计

- `/api/users`、`/api/sessions`、`GameSession` 和单一 `User.role` 语言。
- 浏览器与后端同时拥有生成和状态决策的双权威结构。
- `UserQuota` 与 Quota Plan/Assignment 并存。
- Controller 中散落的 `ADMIN` 判断和粗粒度 `*.manage` 权限。
- 开发 bootstrap Account、生产默认 Account seed、示例 Ops 数据混入迁移。
- Pipeline/Deployment 数据被解释为 Admin 运维控制面。
- 浏览器断线、重试和 Provider 调用之间没有持久化 Generation Attempt 契约。

## Java 后端

### 已实现基础

- Spring Boot 3.3.5、Java 21 和 Maven 构建。
- Flyway、PostgreSQL driver、MyBatis Plus、Sa-Token、Redis、MinIO 和 Bouncy Castle 依赖。
- API envelope、分页、统一异常、traceId filter 和当前用户上下文。
- 注册、登录、refresh cookie、logout、`me`、密码哈希和认证会话持久化。
- Account/用户资料、当日 Usage 摘要、存档列表投影。
- Admin Account 列表、认证会话列表、角色修改和会话删除。
- 健康与 readiness 基础。
- Flyway V1 schema 和 V2 基础 seed。

### 需要立即修正的基础债

- 所有业务路由仍是无版本 `/api/...`，目标必须切到 `/api/v1/...`。
- 外部合同仍使用 User 和 Session，而不是 Account、Adventure 和 Authentication Session。
- `findRoleCodesByUserId` 仍把遗留 `User.role` 与 `UserRoleAssignment` 做并集，违反唯一授权源决策。
- Admin 仍按角色字符串和遗留角色更新工作，而不是业务 Permission 与多 Role Assignment。
- access token 生命周期和前端持有方式尚未完成“内存 access token + HttpOnly rotating refresh cookie”全链路。
- 生产 Flyway V2 仍写入默认 Account、演示数据和 Ops 样例，必须拆成 Reference Data、fixture 和一次性首管理员 bootstrap。
- H2 仍是默认 Spring 测试数据库，不能验证 PostgreSQL 引号、枚举、JSONB 和 Flyway 行为。
- 缺少 Testcontainers、Actuator/Micrometer、结构化日志和 OpenAPI 客户端生成门禁。

### 尚未实现的核心域

- Adventure、Draft/Active/Completed/Abandoned 生命周期。
- Character 与 Adventure 一对一所有权、Legacy。
- World 与不可变 World Revision、Git manifest importer。
- Player Intent、Choice opaque id、optimistic version 和 command idempotency。
- Adventure snapshot 与不可变 Turn ledger。
- Generation Attempt、Provider request、取消、恢复、Job lease 和 fallback。
- Narrative Proposal 与 Adventure Rules 的校验和提交。
- 服务端 Event、Ending、属性和 Choice 决策。
- Model Profile Revision 与 Generation Policy Release。
- Quota Plan Revision、Quota Window、Reservation、Usage、Adjustment。
- 自定义 World、Publication Review、Safety Block、上传和内容治理。
- Audit、Jenkins 状态投影、完整 Admin 工作区和 Test Console。

## 数据模型

### 可复用部分

- PostgreSQL 已经有 Account、认证会话、角色权限、Feature、Quota、World、Character、GameSession、GameTurn、LLM log、上传、审核、审计和部署记录的基础表。
- 现有 quoted table names 可作为 Java expand-then-contract 的起点，避免 API 语言调整和物理重命名同时发生。

### 需要演进的部分

- 保留物理 `"User"` 和 `"GameSession"` 作为临时映射，但 Java API 只暴露 Account 和 Adventure。
- 迁移并删除 `User.role` 权威语义。
- 以 Quota Plan/Revision/Assignment/Window/Reservation/Usage/Adjustment 替换 `UserQuota` 和单日聚合权威。
- 新增 Generation Attempt 及 Provider request 审计，Turn 只表示成功提交。
- 将可变 World Template 演进为 World + immutable World Revision。
- 为 Model Profile、Generation Policy 和其他行为配置增加版本发布生命周期。
- 所有危险替换遵循 Java-only expand-then-contract；不保留 Nest 兼容，也不自动 down migration。

## 运行与部署

### 当前事实

- `config/local-stack.env.example` 默认 `API_RUNTIME=java`。
- `stack-deploy.sh` 同时支持 `nestjs` 和 `java`，Java 打包默认跳过测试。
- `render-stack-config.sh` 无论选择哪个 runtime 都会生成 `apps/api/.env`。
- 当前部署流程是启动基础设施、构建选择的 API、启动 Web/Admin，并等待健康检查。
- `docker-compose.prod.yml` 仍构建 Nest `Dockerfile.api`，不是最终 Java Compose。

### 目标差距

- M1 需要 fully automated stop-the-world cutover：preflight、maintenance lock、停止、备份、构建测试、Flyway/backfill、验证、启动、smoke、报告。
- 必须支持 `--dry-run`、`--resume` 和显式 restore；失败保持服务停止，不自动恢复 Nest。
- 切换后删除 runtime switch 和 Nest 环境渲染。
- Jenkins 负责部署与回滚操作；Admin 只观察签名状态投影并跳转。

## 构建与测试基线

2026-07-16 实际执行结果：

| 命令 | 结果 | 说明 |
| --- | --- | --- |
| `npm run build` | PASS | Player Web 构建成功；主 chunk 约 520 kB，有拆包警告 |
| `npm run build:admin` | PASS | Admin 构建成功 |
| `mvn -f apps/server-java/pom.xml test` | FAIL | 15 tests，1 failure，1 skipped |

Java failure 是 `UserControllerTest` 把 Usage 日期硬编码为 `2026-07-09`，运行日为 `2026-07-16`。这暴露出应用时间没有通过可控 `Clock` 注入。被跳过的测试是实际 PostgreSQL Flyway schema test，只有设置外部数据库环境变量才运行。

当前 Controller 测试主要使用手写 Fake Mapper 和 standalone MockMvc。它们适合快速契约反馈，但不能替代真实 PostgreSQL、Flyway、事务、并发和 Job lease 测试。

## 与旧总计划的冲突

`2026-07-09-java-backend-full-rebuild-cutover.md` 已不再可执行，主要原因如下：

1. 它在完整能力追平后才统一切换；新策略在第一条完整玩家链路后完成 M1 runtime cutover。
2. 它复制 `/api/users`、`/api/sessions` 和旧响应；新合同从 `/api/v1/account` 与 `/api/v1/adventures` 开始。
3. 它把 SSE 放在首批生成任务；M1 先同步完成，SSE 属于 M2。
4. 它没有 Generation Attempt、取消、恢复、幂等、Turn ledger 和服务器 Rules 边界。
5. 它允许粗粒度 User/Admin 和旧角色行为；新授权只认多 Role Assignment 与固定 Permission catalog。
6. 它在生产 Flyway 中写默认 Account 和演示数据；新策略严格分离 Reference Data、fixture 和首管理员 bootstrap。
7. 它把 Ops Pipeline/Release/Deployment 做成 Admin 内部操作；新策略由 Jenkins 操作，Admin 只读观察和跳转。
8. 它按后端模块横向拆任务；新计划按 schema、Java、OpenAPI、Web/Admin、Permission 和测试贯通的纵向切片交付。
9. 它没有移动端、Test Console、Quota Window、配置发布生命周期和 M3 商业就绪门槛。

## 优先风险

| 风险 | 影响 | 计划控制 |
| --- | --- | --- |
| 浏览器与 Java 双权威 | 重复 Turn、作弊、恢复不一致 | M1 先建立 Player Intent、Attempt、Rules 和 ledger |
| H2/Fake Mapper 过度代表真实 DB | 迁移、JSONB、锁和并发上线后失败 | 第一 issue 建 Testcontainers PostgreSQL 基线 |
| 旧角色与新 Assignment 并存 | 越权或撤权不生效 | M1 基础切片迁移并删除旧权威 |
| Provider 调用在事务中或无恢复记录 | 长事务、额度泄漏、重复生成 | Attempt + Reservation + 两段短事务 |
| 配置原地修改 | 历史不可解释、运行中行为漂移 | immutable Revision + publish lifecycle |
| 测试开关散落 | 生产误开、结果不可复现 | 双门禁 Test Console + expiring scenarios |
| Admin 变成通用控制面 | 权限膨胀、外部系统责任混乱 | task workspace + external links only |
| 一次性追平再切换 | 迁移周期过长、Java 永远不是主线 | M1 first complete journey cutover |

## 建议执行起点

第一批实现不应直接创建 Adventure Controller。先完成可重复验证底座和现有身份基础纠正：

1. 引入可控 `Clock`，修复当前 Java 测试基线。
2. 建立 Testcontainers PostgreSQL 和真实 Flyway integration suite。
3. 切换 `/api/v1`、Account 语言和 Java OpenAPI 生成客户端。
4. 将 Role Assignment 变为唯一授权源，并拆分生产 Reference Data 与本地 fixture。
5. 建立 Permission/OpenAPI/menu drift gate。
6. 在此底座上以 Fake LLM 完成 Draft Adventure 和 Opening tracer。

完整顺序见 `../superpowers/plans/2026-07-16-java-backend-rebuild-master-plan.md`。

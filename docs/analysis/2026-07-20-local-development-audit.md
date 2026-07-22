# 2026-07-20 本地开发审计

## 审计范围

本文记录 2026-07-20 核实的本地配置、仓库清理、Docker 运行状态和管理员登录信息，并在 2026-07-22 补充最新验证结果。本文是运维交接记录，不替代产品路线图或架构 ADR。

## 已确认的配置事实

当前生效的 Codex 全局配置位于仓库外：

`/Users/drago/.codex/config.toml`

当前相关配置为：

```toml
model = "gpt-5.6-sol"
model_reasoning_effort = "xhigh"
```

该文件不包含 `fast`、`service_tier` 或 `priority`，因此配置文件中没有可以删除的 Fast 开关。Fast 服务层级和推理强度是两个独立控制项。当前文件中最可能增加响应时间的是 `xhigh`；将其改为 `medium` 是另一项速度与质量取舍，本次审计没有擅自修改。

当前文件也不同于用户此前提供的配置：配置的 provider 和 endpoint 已经发生变化。provider endpoint 和凭据不写入仓库文档。

仅凭本仓库或 `config.toml` 无法证明当前 Codex 运行时请求使用了哪个 service tier。本次环境无法获取官方手册，因此本文不声称外部 provider 接受或拒绝了 Fast 请求。

## 仓库清理

本次完成了以下仓库卫生处理：

- `.runtime-cutover/` 和 `.qoder/` 已从工作树移出，并移动到 `/private/tmp/intavern-cleanup.y1wZrL`，使运行证据和生成文档在审查期间仍可恢复。
- `.eslintrc.json` 已删除，因为项目使用扁平配置 `eslint.config.js`；旧文件引用的规则不属于当前生效配置。
- 空的临时文件 `exports_list.txt` 已删除。
- `.runtime-cutover/`、`.qoder/`、`.kiro/`、`config/cutover-*.env` 和 `exports_list.txt` 已加入 `.gitignore`。
- `.kiro/` 保留在本地，因为现有迁移计划明确将其视为无关的工具目录；该目录只忽略，不删除。
- `config/cutover-e2e.env` 和 `config/cutover-fail.env` 已保留并忽略。它们包含本地数据库、MinIO、JWT 和 bootstrap 配置，禁止进入版本控制。
- `apps/web/package-lock.json` 原有修改未被更改或暂存。
- `infra/env/postgres.env`、`minio.env` 和 `pgadmin.env` 是由配置渲染器生成的凭据文件，已停止由 Git 跟踪并改为 `infra/env/*.env` 统一忽略；本机文件和 Docker volume 均未删除。`infra:up` 现在会先读取 `config/local-stack.env` 自动渲染，再启动 Compose，fresh clone 不依赖仓库内预置密码文件。
- `config/local-stack.env.example` 已移除绑定当前用户下载目录的绝对路径，默认按 checkout 根目录解析；需要非默认位置时才显式覆盖路径变量。
- 历史 `scratch.html` 已删除，并用 `.gitattributes` 禁止在普通 diff 中再次展开其旧内容。该删除不会清除 Git 历史；其中曾出现的真实形态 Provider Key 必须继续按已泄露处理并轮换，不能恢复使用。

以下正式仓库协作文档已纳入版本控制：

- `AGENTS.md`
- `docs/agents/domain.md`
- `docs/agents/issue-tracker.md`
- `docs/agents/triage-labels.md`

## 本地 Docker 服务

Compose 文件为 `infra/docker-compose.yml`。

必须启动的基础设施服务：

- `postgres`：`localhost:5432`
- `redis`：`localhost:6379`
- `minio`：API 为 `http://localhost:9000`，控制台为 `http://localhost:9001`

可选工具：

- `pgadmin`：`http://localhost:5050`，由 `tools` profile 启用

本次直接读取到的 Docker 状态：

- `intavern-postgres`：运行中且健康
- `intavern-redis`：运行中且健康
- `intavern-minio`：运行中且健康
- `intavern-pgadmin`：运行中
- `intavern-minio-init`：退出码为 0

`intavern-minio-init` 对应 Compose 中的 `create-bucket` 服务。它是可重复执行的一次性任务，负责设置 MinIO alias、创建 bucket 并将 bucket 设为 private。成功后退出是预期行为。如需重新执行：

```bash
docker compose -f infra/docker-compose.yml up create-bucket
```

仅启动基础设施：

```bash
bash scripts/dev-up.sh
```

启动基础设施和 pgAdmin：

```bash
bash scripts/dev-up.sh --profile tools
```

Java API、玩家 Web 和管理端 Web 不由该基础设施 Compose 文件启动，而由本地栈脚本启动：

```bash
bash scripts/stack-deploy.sh config/local-stack.env
```

默认本地应用端口为：API `3000`、玩家 Web `5173`、管理端 Web `5174`。

## 管理员账号

当前 PostgreSQL 数据库中存在 `admin@example.com` 账号，状态为 `ACTIVE`。项目文档规定的 Java 本地 fixture 凭据为：

```text
邮箱：admin@example.com
密码：Admin123456!
```

该凭据仅用于本地开发和测试 fixture，不是生产凭据。

另外两条凭据路径不能与 Java 管理员 fixture 混淆：

| 范围 | 地址 | 邮箱 | 密码 | 生效条件 |
| --- | --- | --- | --- | --- |
| Java 管理员 fixture | `http://127.0.0.1:5174` | `admin@example.com` | `Admin123456!` | 已应用本地 fixture |
| Java 首位管理员 bootstrap | Java API | `admin@example.com` | 本地栈默认值 `admin123456` | 显式开启 bootstrap 且数据库中不存在管理员 |
| pgAdmin | `http://localhost:5050` | `admin@example.com` | `admin123456` | pgAdmin 服务正在运行 |

`Admin123456!` 和 `admin123456` 是有意区分的两个值。bootstrap 默认值不能作为已创建 fixture 账号密码的证明。

## 验证结果

### 2026-07-22 最新证据快照

以下结果均来自当前工作树已经完成的验证，不把静态检查或假服务结果冒充为真实 Provider 证据：

- Java 全量 `mvn verify`：224/224，0 failure、0 error、0 skip，用时约 1 分 31 秒。
- PostgreSQL/Testcontainers OpenAPI 合约：2/2 通过；OpenAPI drift check 通过。
- 快速 P0 聚合门禁 `npm run test:p0:unit`：31/31 通过，测试自身约 3 秒。
- Admin 单测：15/15 通过；Admin production build 通过。
- `stack-deploy.sh` 真实运行连续两次通过内置 P0：Admin/Player 登录成功、10 个官方 World 可用、Admin 三项核心查询成功。
- Admin real Playwright：1/1 通过，覆盖登录、refresh、账号、冒险、Test Console 和退出。
- 定向 ESLint 与 `git diff --check` 通过。

`stack-deploy.sh` 曾存在 readiness 竞态：它只等待 `/api/health`，而该端点可以在官方 World 导入和本地 fixture 完成前返回 200，紧接着的登录 smoke 便可能得到 401。脚本现改为等待 `/actuator/health/readiness`；相应脚本测试会模拟 health 已为 200、readiness 连续为 503 的阶段，并确认 P0 只能在 readiness 成功后开始。连接超时和请求总时长也已设为有界值。

上述两次真实 stack 结果证明应用在命令生命周期内可启动并通过 smoke。Codex 执行环境会回收其后台子进程，因此这些结果仍不能代替用户真实终端中对脚本退出后 3000/5173/5174 持续存活的验收。

### DeepSeek 证据边界

- `npm run test:p0:deepseek` 默认是惰性命令，只输出 `{"status":"NOT_RUN"}`。
- 本轮没有提供或使用新的真实 DeepSeek Key，因此尚未验证 DeepSeek 网络连通性、协议兼容性或回复质量。
- 脚本和假服务测试覆盖 Opening、Choice、FreeText、Usage、短中文输出约束、Draft 创建响应丢失恢复、临时 Provider revision compare-and-set、晚到 PUT 防复活、请求失败后的显式取消，以及 Attempt 终态先于 Provider/Authentication Session 清理；默认模型为 `deepseek-chat`，runner 默认请求超时为 110 秒。
- 显式取消和失败恢复编排已经实现并由假服务覆盖，但尚未在真实 DeepSeek 下验收，不能将 P0-D 标为完成。

### 已发现但未修复的 SSE P1 问题

全量验证中的 SSE 客户端主动断开会先记录 `Broken pipe`。断开本身属于预期网络事件，且现有测试仍通过、未观察到额外 Turn 或 Attempt；但随后全局异常处理又尝试向已经协商为 `text/event-stream` 的响应写普通 JSON，导致 `HttpMessageNotWritableException`。这说明业务持久化语义已受测试保护，但传输层异常收口仍有缺陷，已在 Issue 12 作为 P1 保留，不能表述为“断连错误已完全处理”。

### 较早的聚焦验证

- `GenerationTransactionServiceTest`：4/4 通过。
- `GenerationGovernanceIntegrationTest`：显式应用 `M1_ACTIVE` 后，8/8 通过。
- `mvn -DskipTests compile`：通过。

第一次集成测试暴露的是测试状态缺陷，不是产品逻辑缺陷：生成策略校验正确要求 ACTIVE 状态的世界和模型版本，但测试本身没有建立该状态。测试现在通过现有测试控制台 fixture endpoint 建立前置状态，不再依赖测试方法执行顺序。

以下行为仍缺少完整证据，属于后续工作：

- 使用新 Key 完成真实 DeepSeek Opening、Choice、FreeText、Usage、取消和失败恢复验收。
- Fake-LLM 加 PostgreSQL 端到端验证，证明 `maxProviderRequests=1` 时 Adventure 和 custom-world 都只会产生一次 provider 请求。
- 策略校验后、激活前替换 ACTIVE 世界或模型配置的并发测试。
- route-only 和 diagnostics-only 角色的真实 HTTP 权限矩阵测试。

## 更快且更可靠的工作循环

此前流程缓慢是多个流程缺陷叠加造成的，不是某一个测试本身太慢：

1. 在整理 API、权限、数据库和运行时状态验收矩阵之前，就开始了跨模块实现。
2. 在检查 Docker 和 Testcontainers 可达性之前，就尝试运行集成测试。
3. 测试 fixture 没有始终由测试方法自身建立，执行顺序可能掩盖缺失的前置条件。
4. 静态审查和行为审查进行得太晚。

本次审计采用的工作循环调整为：

1. 阅读 Issue 和 ADR，先定义状态矩阵与权限矩阵。
2. 静态检查 Controller 权限、DTO/OpenAPI 结构、数据库迁移和运行时消费者。
3. 运行纯单元测试和编译检查。
4. 在启动 Testcontainers 集成测试前检查 Docker 可达性。
5. 只运行当前垂直切片对应的聚焦集成测试类。
6. 最后执行差异审查和规格审查，并明确记录尚未验证的边界。

这套流程既不会把编译通过或单元测试通过冒充成数据库工作流的完整证据，也避免为每个小改动重复运行完整测试套件。

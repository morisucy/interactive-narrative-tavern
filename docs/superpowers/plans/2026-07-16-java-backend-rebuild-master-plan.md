# Java Backend Rebuild Master Plan

状态：已确认

确认日期：2026-07-16

目标分支：`feature-backend-service-20260623`

> 本计划取代 `2026-07-09-java-backend-full-rebuild-cutover.md` 作为 Java 重建的执行基线。旧文件仅保留历史追溯价值，不再用于领取任务或判断完成度。

## 目标

将 Interactive Narrative Tavern 收敛为 Java 权威的可恢复交互叙事系统：

- Java 立即成为唯一新开发后端。
- 第一条完整玩家链路通过后完成 M1 runtime cutover。
- M2 完成全部保留能力并删除 NestJS 运行面。
- M3 达到可安全公开上线的条件，但不要求实际公开上线。
- Player Web 和 Admin Console 均保持 PC 优先并完整响应式支持移动设备。
- M3 后再独立评估 PWA、Capacitor、React Native 或原生 App。

当前代码事实和差距见 [项目现状与差距分析](../../analysis/2026-07-16-project-state-and-gap-analysis.md)。产品需求见 [本地 PRD](../../../.scratch/java-backend-rebuild/PRD.md)。

## 不可变执行约束

1. NestJS 只作为 M2 结束前的只读行为参考，不再接收产品功能。
2. Java cutover 后 NestJS 永远不是 rollback target。
3. PostgreSQL 是唯一 readiness-critical dependency；Redis、MinIO、邮件、模型和 Job Runner 按能力降级。
4. Flyway 是唯一 schema 迁移入口；Java 迁移不维护 Nest/Prisma runtime 兼容。
5. 不手工修改数据库，包括本地测试。修复代码、migration、fixture 或可审计 repair job 后重跑。
6. Adventure 状态、Choice、Event、Ending 和规则结果只由 Java 提交。
7. 浏览器只能提交 `adventureId + expectedVersion + commandId + PlayerIntent`。
8. Provider 调用不能占用数据库事务；Generation Attempt 先持久化，再调用，再短事务提交。
9. Turn 只表示成功提交的状态迁移；失败、取消和超时只属于 Generation Attempt。
10. 所有产品 API 从 `/api/v1` 开始，M1 cutover 后冻结 v1 兼容性。
11. Web 和 Admin 只消费 Java OpenAPI 生成客户端，不保留永久双后端响应分支。
12. Permission、Role Template、客户端菜单、前端门禁和授权测试随每个纵向切片同步更新。
13. 外部服务的操作留在 Jenkins、Grafana、pgAdmin、MinIO 等专用控制台；Admin 只显示摘要和 allowlisted link。
14. 测试绕过只能进入双门禁 Test Console；production-like profile 发现绕过时拒绝启动。
15. 支付、订阅、Kubernetes 和 Tempo 不属于 M1-M3。

## 目标架构

```mermaid
flowchart LR
    WEB["Player Web\nReact + TanStack Query"]
    ADMIN["Admin Console\nTask workspaces"]
    APP["Future App\nPost-M3 discovery"]
    API["Java /api/v1\nSpring Boot modular monolith"]
    JOB["Persisted Job Runner\nSame build, switchable process"]
    PG[("PostgreSQL\nAuthoritative state")]
    REDIS[("Redis\nOptional cache/acceleration")]
    MINIO[("MinIO\nOptional object capability")]
    MODEL["Model Providers\nRegistered routes"]
    MAIL["Mail Provider"]
    JENKINS["Jenkins\nDeployment authority"]
    OBS["Prometheus / Grafana / Loki\nM3"]

    WEB --> API
    ADMIN --> API
    APP -. after M3 .-> API
    API --> PG
    JOB --> PG
    API -. optional .-> REDIS
    API -. optional .-> MINIO
    API -. generation .-> MODEL
    API -. delivery .-> MAIL
    JENKINS -. signed status .-> API
    API -. metrics/logs .-> OBS
    ADMIN -. allowlisted links .-> JENKINS
    ADMIN -. allowlisted links .-> OBS
```

Java 保持一个可部署构建。默认进程同时承载 HTTP 和 persisted Job Runner；后续可通过环境开关启动相同构建的专用 worker，不在没有容量证据时拆服务。

## 核心领域合同

### Adventure

```text
DRAFT -> ACTIVE -> COMPLETED
                  -> ABANDONED
```

- 创建 Adventure 时先持久化 DRAFT，再生成 Opening。
- Opening Turn 成功提交后进入 ACTIVE。
- Ending 由 Adventure Rules 决定并进入 COMPLETED。
- 玩家显式放弃进入 ABANDONED。
- Archive 和 deletion 是独立 retention/visibility 维度，不是 lifecycle 状态。
- 一个 Character 只属于一个 Adventure。
- New Game Plus 创建新的 Adventure 和 Character，通过 Legacy 指向 Completed Adventure。

### Turn 与 Generation Attempt

```mermaid
stateDiagram-v2
    [*] --> ACCEPTED: validate command/version and reserve quota
    ACCEPTED --> RUNNING: provider request starts
    RUNNING --> SUCCEEDED: proposal validated and Turn committed
    RUNNING --> FAILED: provider/rule failure
    RUNNING --> CANCEL_REQUESTED: explicit player stop
    CANCEL_REQUESTED --> CANCELLED: commit prevented
    FAILED --> [*]: release reservation
    CANCELLED --> [*]: release reservation
    SUCCEEDED --> [*]: settle Usage
```

- 同一 Adventure 同时最多一个活动 Attempt。
- 相同 commandId 永远返回同一 Attempt 或其结果，不重复调用模型或提交 Turn。
- 浏览器刷新、关闭或断线不取消；恢复后按 commandId 或 Adventure 活动 Attempt 查询。
- 显式 Generation Cancellation 会记录取消、尝试终止 Provider 请求，并在 Turn commit 前丢弃迟到结果。
- 已提交 Turn 不可取消或重写。
- 每个 Attempt 最多两次同 Model Profile 内的 Provider 请求。

### 生成权威边界

- LLM 只产生 Narrative Proposal。
- Java Adventure Rules 校验属性标识、边界、变更幅度、Choice、Event 和 Ending。
- Event eligibility、权重、cooldown、effect 和 Ending eligibility 全部由版本化 Rules 计算。
- 服务器随机选择只执行一次，选择结果和规则版本随 Turn 提交；重放不重新随机。
- Turn 记录 Proposal、校验结果、rule version、prompt/policy version、model/profile revision 和最终 state change。

### World 与生成版本

- Adventure 创建时固定 immutable World Revision。
- World Revision 包含世界叙事基础、属性、Rules、Prompt、talent 和 Ending 配置。
- 官方 Revision 来自 Git manifest；用户 Revision 通过应用流程创建。
- 私有 Revision 通过自动检查即可被创建者使用；公开目录需要 Publication Review。
- Safety Block 独立于 Publication Review，可立即阻止处理或使用。
- 每次 Attempt 可在允许的 Model Profile 间选择，并固定一个 Model Profile Revision。
- 新 Attempt 使用最新 compatible Generation Policy Release；安全补丁覆盖旧 Adventure，但不改变固定 World Rules。

### Quota

- Quota Plan + immutable Revision + time-bounded Assignment 是唯一配额政策源。
- Revision 可定义多个 Quota Window，例如每日 generation、每周 token 和 concurrent Attempt。
- 窗口切换不会清零或删除 Usage；只让旧窗口 Usage 不再参与当前计算。
- Attempt 开始创建 Reservation，成功转 Usage，失败或取消自动释放。
- 异常纠错追加 Quota Adjustment，绝不覆盖历史 Usage。

### Account 与授权

- Account 是认证身份；Player 是 Account 参与 Adventure 时的角色；Character 是虚构角色。
- access token 只在浏览器内存，rotating refresh token 使用 HttpOnly cookie。
- 未验证 Account 不能创建 Adventure 或消费模型；local/test 可显式绕过，production-like 拒绝绕过。
- Role Assignment 是唯一 Role 权威；多 Role Permission 取并集，不支持 negative Permission。
- Java 固定 Permission catalog；管理员可自定义 Role、按 Client Application 配置 Menu Grant，并从 Role Template 创建角色。
- 菜单只控制导航展示；API 始终由 Java Permission、Account 状态、资源归属、Feature、Quota、MFA 和 step-up 共同保护。

## API 合同

- 产品资源统一使用 `/api/v1/...`。
- Account 使用 `/api/v1/account` 与 `/api/v1/admin/accounts`。
- Adventure 使用 `/api/v1/adventures`，不保留永久 `/api/sessions` alias。
- Authentication Session 使用明确资源名，不能与 Adventure 混用。
- health、readiness、Actuator 和 OpenAPI 文档不放入业务版本前缀。
- M1 前 v1 是 draft；M1 cutover 后只允许 additive compatible change。
- breaking resource/semantic change 使用新 major path。
- Java OpenAPI 生成共享 TypeScript client，并在 CI 检查 drift。
- 错误响应必须包含稳定 code、message 和 traceId；前端不能靠解析自然语言判断业务错误。

## 数据演进

1. 以现有 PostgreSQL/Flyway V1 为兼容 baseline。
2. API 先切换 Account/Adventure 语言，MyBatis 暂时映射 `"User"` 和 `"GameSession"`。
3. 新结构使用 expand migration 增加，不立即删除旧列。
4. backfill 产生计数、约束、孤儿记录和抽样内容报告。
5. Java 先只读新权威结构并观察。
6. 后续 contract migration 删除 `User.role`、`UserQuota` 和废弃结构。
7. 物理表重命名是 cutover 后的独立 migration，不与领域功能同批。
8. cutover 保留 durable Accounts、profiles、roles、quota、Adventures、Turns、Worlds、uploads、Audit 和 Usage；撤销旧 Authentication Sessions，重建 cache/projection。
9. 无法迁移的 durable record 进入显式 quarantine，不伪造关系也不静默删除。

## 前端状态与设备

- TanStack Query 管理 Account、Adventure、Turn、Attempt、Quota、World 和 Admin server state。
- Zustand 只保留 setup draft、临时输入、面板开关、动效和其他本地 UI state。
- M1 Player 主链路同时通过桌面与手机竖屏。
- M2 每个新增 Web/Admin slice 同步响应式适配。
- M3 验证 mobile Safari/Chrome、横屏、safe area、虚拟键盘、触控、弱网、reduced motion 和性能。
- 固定 Playwright viewport：`360x800`、`390x844`、`768x1024`、`1440x900`。
- M1-M3 不交付 native App 或离线生成；M3 后 issue 31 进行 App discovery。

## Admin Console

默认工作区：

1. Overview：能力健康、stuck Attempt、待审核内容和安全异常。
2. Player Support：Account、Authentication Session、Adventure 诊断和删除恢复。
3. Access and Features：Role、Permission catalog、Role Template、Client Menu、Feature。
4. Quota and Usage：Plan Revision、Assignment、Usage、Reservation、Adjustment。
5. Content Governance：World、Revision、Publication Review、Safety Block、upload。
6. Generation Governance：Model Profile、Generation Policy、Provider health、Attempt diagnostics。
7. Audit：高权限操作、配置激活、安全事件和 repair record。
8. Operations：Jenkins、Grafana、Alertmanager、Loki、pgAdmin、MinIO 的只读摘要和跳转。
9. Test Console：只在 local/test 双门禁下出现。

Admin 可以执行拥有的产品领域命令，但不能：

- 编辑 Adventure snapshot 或 Turn ledger。
- 修改 narrative、属性、Choice、Event 或 Ending。
- 代登录、获取用户 token、查看/直接设置密码。
- 通过页面执行 SQL、脚本、部署、rollback、数据库 restore 或对象存储运维。
- 查看或编辑 Provider API key；生产 Model Profile 只能引用 deployment-registered route。

## 配置发布

Quota Plan Revision、Model Profile Revision、Generation Policy Release 和其他行为配置使用：

```text
DRAFT -> VALIDATED -> ACTIVE -> RETIRED
```

- 保存 draft 不改变运行行为。
- 自动校验完成后才能显式 activate。
- ACTIVE immutable；修改创建新 Revision。
- reactivation 只影响未来操作，不重写历史。
- activation、retirement、reactivation 需要独立 Permission、10 分钟 step-up 和 Audit。
- Safety Block 是独立即时保护通道。

## Test Console

双门禁：

1. Spring profile 必须是 `local` 或 `test`。
2. 启动时必须显式 `INTAVERN_TEST_CONSOLE_ENABLED=true`。

production-like profile 发现 console 或任意 bypass 开启时直接拒绝启动。每个 Test Scenario 默认关闭、限定作用域、带 TTL、自动恢复并记录当前状态。

| 分类 | M1 | M2 |
| --- | --- | --- |
| Identity | email verification bypass、mail sink、test Clock、lock/token expiry | 删除恢复与邮件失败场景 |
| Model | Fake LLM、loopback Ollama/LM Studio、ephemeral online provider | SSE provider scenarios |
| Generation failure | fixed/slow/timeout/empty/malformed/failure/fallback/cancel race | stream disconnect、late chunk |
| Adventure | Opening、Turn、version conflict、duplicate command | World、Legacy、review scenarios |
| Quota | exhausted/window rollover/reservation release/concurrency | Adjustment 与 revision migration |
| Job Runner | recovery essentials | pause/lease expiry/crash boundary/redelivery |
| Optional dependency | model/Redis degradation | MinIO/mail/Jenkins degradation |
| Fixture | named Account/World/Adventure scenarios | upload/review/Admin scenarios |
| Diagnostics | traceId、Attempt、capability and TTL | full job/provider projection |

禁止 arbitrary SQL、shell、HTTP target、Permission bypass、ownership bypass、quota bypass 和 rule bypass。生产 backup、deploy 和 security drills 进入 Jenkins/automation，不进入 Test Console。

## 交付方式

每个 issue 是纵向 tracer bullet：

```text
Flyway/data -> Java domain/API -> OpenAPI client -> Web/Admin -> Permission/menu -> tests/docs
```

宽范围机械变更才允许 expand-contract issue。任何 slice 完成时必须可单独 demo 或验证，且保持当前主分支可构建。

## M1: Java Runtime Cutover

目标：Java 独立完成第一条真实玩家链路并成为默认、唯一 runtime；Nest 代码保留为 M2 参考，但不再可作为 rollback。

### 执行顺序

1. [Issue 01: PostgreSQL-first verification harness](../../../.scratch/java-backend-rebuild/issues/01-postgresql-first-verification-harness.md)
2. [Issue 02: v1 Account auth and access](../../../.scratch/java-backend-rebuild/issues/02-v1-account-auth-and-access.md)
3. [Issue 03: versioned Reference Data and core Test Console](../../../.scratch/java-backend-rebuild/issues/03-versioned-reference-data-and-test-console.md)
4. [Issue 04: Draft Adventure and Opening Turn](../../../.scratch/java-backend-rebuild/issues/04-draft-adventure-opening-turn.md)
5. [Issue 05: idempotent Choice and FreeText Turns](../../../.scratch/java-backend-rebuild/issues/05-idempotent-player-intent-turns.md)
6. [Issue 06: authoritative Adventure Rules](../../../.scratch/java-backend-rebuild/issues/06-authoritative-adventure-rules.md)
7. [Issue 07: cancellable and recoverable Generation Attempts](../../../.scratch/java-backend-rebuild/issues/07-generation-attempt-cancellation-and-recovery.md)
8. [Issue 08: quota windows and accounting](../../../.scratch/java-backend-rebuild/issues/08-quota-windows-and-accounting.md)
9. [Issue 09: responsive list, resume, and query state](../../../.scratch/java-backend-rebuild/issues/09-responsive-adventure-query-state.md)
10. [Issue 10: automated Java runtime cutover](../../../.scratch/java-backend-rebuild/issues/10-automated-java-runtime-cutover.md)

### M1 hard gate

- Register/login/refresh/logout and guarded local email bypass work through `/api/v1` generated client.
- One official Git World Revision and eligible Model Profile can create Draft and successful Opening Turn.
- Choice and FreeText create server-validated Turns with optimistic concurrency and idempotency.
- Event and Ending are decided by Java Rules.
- Explicit stop cancels before commit; disconnect resumes; restart recovers/terminates Attempt safely.
- Reservation/Usage/Window behavior is atomic under concurrent requests.
- Adventure list and resume survive browser refresh; server state is in TanStack Query, not Zustand authority.
- Player journey passes Playwright at desktop and phone portrait.
- Real PostgreSQL/Testcontainers, Fake LLM E2E, OpenAPI/Permission/menu drift and migration tests pass.
- Actuator/Micrometer and structured logs expose M1 signals.
- cutover `--dry-run`, normal run, failure stop, `--resume` and explicit restore have been rehearsed.
- Compose defaults to Java with no Nest runtime branch; legacy sessions are revoked; durable counts validate.

M1 explicitly excludes SSE, custom public World workflow, New Game Plus, complete Admin workspaces, monitoring platform, billing, Kubernetes and App.

## M2: Backend Capability Parity

目标：所有确认保留的 Player、Admin、content、generation 和 support 能力由 Java 完整拥有，随后删除 Nest runtime code 和 Prisma runtime dependency。

### 执行顺序

11. [Move Player Web to apps/web](../../../.scratch/java-backend-rebuild/issues/11-move-player-web-to-apps-web.md)
12. [Resumable SSE generation](../../../.scratch/java-backend-rebuild/issues/12-resumable-sse-generation.md)
13. [Private custom World Revisions](../../../.scratch/java-backend-rebuild/issues/13-private-custom-world-revisions.md)
14. [World review, publication, and Safety Block](../../../.scratch/java-backend-rebuild/issues/14-world-review-publication-and-safety.md)
15. [New Game Plus through Legacy](../../../.scratch/java-backend-rebuild/issues/15-new-game-plus-legacy.md)
16. [Player Support and Access Admin](../../../.scratch/java-backend-rebuild/issues/16-player-support-and-access-admin.md)
17. [Quota and Generation Governance Admin](../../../.scratch/java-backend-rebuild/issues/17-quota-and-generation-governance-admin.md)
18. [Content Governance and Audit Admin](../../../.scratch/java-backend-rebuild/issues/18-content-governance-and-audit-admin.md)
19. [Jenkins status and external Ops links](../../../.scratch/java-backend-rebuild/issues/19-jenkins-status-and-ops-links.md)
20. [Account mail and support workflows](../../../.scratch/java-backend-rebuild/issues/20-account-mail-and-support-workflows.md)
21. [M2 Test Scenarios and Job Runner operations](../../../.scratch/java-backend-rebuild/issues/21-m2-test-scenarios-and-job-runner.md)
22. [Retire NestJS and browser cloud providers](../../../.scratch/java-backend-rebuild/issues/22-retire-nestjs-and-browser-cloud-providers.md)

### M2 hard gate

- `apps/web` is the only Player Web location and behavior remains intact.
- SSE preserves Attempt idempotency, cancellation, recovery and Turn commit rules.
- Custom World upload, private use, review, public catalog and Safety Block are complete.
- New Game Plus creates new Adventure/Character and immutable Legacy relationship.
- All Admin workspaces, custom Roles, Client Menus, Role Templates and configuration release workflows function through Java.
- Mail, audit, export, background recovery and external Ops projection are complete.
- Web/Admin remain responsive at all fixed test viewports.
- Every retained Nest behavior has a Java E2E or explicit rejection record.
- No active scripts, Compose, CI, docs or frontend path requires `apps/api`, Prisma runtime or browser cloud credentials.
- `apps/api` runtime code is removed at issue 22; physical legacy table cleanup may continue separately by expand-contract.

M2 excludes billing, production monitoring platform, MFA/step-up completion, full deletion compliance, production recovery drills, Kubernetes and App.

## M3: Commercial Readiness

目标：在不要求实际公开上线的前提下，证明单机 Compose 产品可安全部署、观察、恢复和运营。

23. [Production profiles, MFA, step-up, and secrets](../../../.scratch/java-backend-rebuild/issues/23-production-security-and-step-up.md)
24. [Account deletion, recovery, export, and anonymization](../../../.scratch/java-backend-rebuild/issues/24-account-deletion-and-privacy.md)
25. [Encrypted raw LLM retention](../../../.scratch/java-backend-rebuild/issues/25-encrypted-llm-retention.md)
26. [Monitoring and alerting platform](../../../.scratch/java-backend-rebuild/issues/26-monitoring-and-alerting-platform.md)
27. [Backup and restore objectives](../../../.scratch/java-backend-rebuild/issues/27-backup-and-restore-objectives.md)
28. [Production Jenkins deployment and maintenance](../../../.scratch/java-backend-rebuild/issues/28-production-jenkins-deployment.md)
29. [Load, degradation, security, and mobile readiness](../../../.scratch/java-backend-rebuild/issues/29-nonfunctional-readiness.md)
30. [Commercial readiness rehearsal](../../../.scratch/java-backend-rebuild/issues/30-commercial-readiness-rehearsal.md)

### M3 hard gate

- production-like profile fails closed for Test Console, bypass, missing secrets and unsafe provider routes.
- privileged Account requires TOTP MFA and 10-minute step-up for dangerous actions.
- Account deletion has immediate revoke, 30-day recovery, export, final erase/anonymize and Audit.
- raw prompt/response encrypted retention expires at 30 days while committed Turn content follows Adventure retention.
- Prometheus, Grafana, Alertmanager and Loki collect and alert on agreed signals.
- PostgreSQL WAL and MinIO versioned off-host backup meet RPO 15 minutes; isolated restore meets RTO 2 hours.
- Jenkins owns deploy/rollback and maintenance automation; Admin only observes signed projection and links out.
- load, concurrent Attempts, optional dependency failure, security, weak network and mobile matrix pass.
- production-equivalent rehearsal completes from empty host through deploy, smoke, backup, failure and restore.

M3 does not require domain purchase, public registration or public traffic. It excludes billing, Kubernetes, Tempo and unmeasured multi-host/worker split.

## Post-M3

31. [Research mobile App delivery options](../../../.scratch/java-backend-rebuild/issues/31-mobile-app-discovery.md)

该 issue 只做可行性研究和推荐，不预设 PWA、Capacitor、React Native 或 native。决策依据包括 Web 复用、secure token storage、push/deep link、App Store 发布、弱网体验、生成在线依赖、维护成本和真实用户需求。

## Cutover runbook contract

M1 自动化脚本必须按以下阶段持久化 checkpoint：

1. `preflight`：配置、磁盘、Docker、Java、Node、数据库连接和备份目标。
2. `maintenance-lock`：拒绝新写入并等待活动 Attempt 到安全边界。
3. `stop-apps`：停止 Nest/Web/Admin/API 进程，基础设施按策略保留。
4. `backup`：创建并验证 PostgreSQL/MinIO recovery point。
5. `build-test`：Java、Web、Admin、OpenAPI、drift 和 E2E gate。
6. `migrate`：Flyway expand、backfill 和 session revoke。
7. `validate-data`：count、constraint、quarantine 和抽样 hash/report。
8. `start-java`：启动 Java、Web、Admin 与 required Job Runner。
9. `smoke`：health、auth、Adventure journey、cancel/recovery、quota 和 Admin link。
10. `report`：记录版本、migration、backup、duration、结果和下一步。

`--dry-run` 不改变状态；`--resume` 从最后安全 checkpoint 继续；restore 是显式独立命令。任何失败保持应用停止并保留 maintenance lock，不自动恢复 Nest，不自动 restore。

## 测试策略

| seam | 目标 |
| --- | --- |
| Pure rule tests | Adventure Rules、quota math、state machines、compatibility selection |
| PostgreSQL integration | Flyway、MyBatis SQL、JSONB、enum、locking、lease、transactions |
| HTTP contract | auth、ownership、Permission、idempotency、error code、traceId |
| Fake LLM E2E | Opening 到 Ending 的完整 deterministic journey |
| Provider contract | OpenAI-compatible、Ollama、LM Studio 和 temporary online route |
| Generated client | OpenAPI generation clean、Web/Admin compile without handwritten drift |
| Playwright | desktop/mobile journey、Admin responsive、virtual keyboard/overflow/screenshots |
| Cutover tests | dry-run、resume、failure-stop、restore、data reconciliation |
| M3 operational | load、degradation、alerts、backup/restore、security and runbooks |

默认最高测试 seam 是“真实 Java HTTP + Testcontainers PostgreSQL + Fake external adapters”。Controller fake tests可以保留快速反馈，但不能作为 milestone gate。

## Permission 与菜单同步门禁

每个受保护 slice 必须同时交付：

- 稳定 Permission code 和服务器 enforcement metadata。
- Reference Data migration。
- Role Template 影响说明。
- 每个 Client Application 的 Menu Grant/route projection。
- Web/Admin route、action 和 empty/forbidden state。
- anonymous `401`、unauthorized `403`、ownership 和 step-up tests。
- CI 生成的 endpoint-to-Permission/menu matrix。

CI 必须拒绝受保护 endpoint 缺 Permission、菜单/模板引用不存在 code、public allowlist 漂移和前端引用未生成 API operation。

## 关键观测信号

M1 暴露：

- API latency/error by operation。
- active/stuck Generation Attempt、provider latency/error/token。
- quota reservation leak、idempotency conflict、optimistic conflict。
- Job lease/retry/dead-letter。
- PostgreSQL pool/Flyway/readiness。
- optional capability state。
- structured log traceId、accountId、adventureId、attemptId，敏感内容默认不入日志。

M3 才部署完整 Prometheus/Grafana/Alertmanager/Loki。Tempo 延后。

## 风险控制

| 风险 | 防线 |
| --- | --- |
| scope creep 阻塞 cutover | M1 hard gate 与明确 exclusions |
| duplicate provider/Turn | command idempotency + one active Attempt + commit version check |
| quota leak | Reservation state machine + recovery job + append-only reconciliation |
| rule/prompt behavior drift | pinned World Revision + recorded Generation Policy Release |
| production test bypass | profile + startup gate + fail-closed validation |
| admin overreach | task workspaces + Permission + no DB/editor/impersonation |
| external ops ownership混乱 | Jenkins status truth + allowlisted links only |
| mobile late rework | viewport E2E in each vertical slice |
| migration data loss | expand/backfill/validate/contract + explicit backup/restore |

## 完成定义

整个计划完成的条件是 M3 hard gate 全部通过并生成可复核的 rehearsal report。Issue 31 的 App discovery 是后续产品研究，不影响 M3 完成状态。

任何 ADR 与 issue 冲突时，以最新 accepted ADR 为准；需要改变 hard-to-reverse decision 时先新增 superseding ADR，而不是在 implementation issue 中静默改变。

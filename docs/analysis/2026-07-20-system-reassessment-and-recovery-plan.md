# 系统重新评估与执行纠偏计划

日期：2026-07-20

## 结论

项目可以继续实现，当前并非“只有计划、没有基础能力”。Java API、管理员登录、Player Web 代理和第一条 Java 玩家链路已经有真实运行证据。此前的主要问题是执行与验收顺序失控：大量 Issue 按模块扩展，但没有把启动、迁移、fixture、登录和首条玩家链路作为每轮开发前后的硬门禁，导致基础兼容问题延迟暴露。

从现在开始暂停新的治理类扩展。P0 基础门禁未持续稳定前，只处理基础链路、迁移兼容、真实模型调用和必要的回归测试。

## 本次已确认事实

| 能力 | 当前结论 | 证据 |
| --- | --- | --- |
| PostgreSQL | 可用 | `intavern-postgres` healthy；tracked Prisma `0_init` 的隔离 Flyway 重放到 V32 通过 |
| Java 构建 | 可用 | `mvn clean package -DskipTests` 成功，226 个主源码文件编译 |
| Java API | 可用 | `GET /api/health` 返回 200，数据库状态 connected |
| 管理员登录 | 可用 | `admin@example.com / Admin123456!` 调用 `/api/v1/auth/login` 返回 200 |
| Player Web | 可用 | `http://127.0.0.1:5173` 返回 200 |
| 前端 API 代理 | 可用 | 经 5173 调用登录返回 200，不再是 502 |
| 可玩预设世界 | 可用 | P0 smoke 返回 10 个官方 World code，全部至少有一个可用 Model Profile |
| 第一条玩家链路 | 可用 | 手机 360/390、平板 768 通过；桌面导航修复后 1440 单独重跑通过；全新 PostgreSQL 隔离栈桌面链路也通过 |
| 本地完整栈 | 内置 P0 连续两次通过 | 两次真实执行 `stack-deploy.sh` 均完成 Admin/Player 登录、10 个官方 World 和 Admin 三项核心查询；这证明本次命令生命周期内链路可用，不等于已证明 Codex 命令退出后的进程持续存活 |
| Admin 前端 | P0 关键页面已通过真实 Java API smoke | Admin 单测 15/15、production build 通过；real-API Playwright 1/1 覆盖登录、refresh、账号、冒险、Test Console 和退出 |
| Java 测试 | 全量通过 | `mvn verify` 224/224，0 failure、0 error、0 skip；包含使用 PostgreSQL/Testcontainers 的 `OpenApiContractTest` 2/2 |
| 快速 P0 门禁 | 全量通过 | `npm run test:p0:unit` 31/31，通过；测试自身约 3 秒 |
| DeepSeek 真实调用 | 尚未执行 | 默认 `npm run test:p0:deepseek` 只返回 `{"status":"NOT_RUN"}`；本轮没有提供或使用新的真实 Key，不能据此声称 DeepSeek 连通性或回复质量已验证 |

## 本次定位并修复的问题

1. 历史 V2/V4/V7 migration 被修改后会产生 Flyway checksum 漂移。三个历史文件已恢复，兼容处理改为递增 V30。
2. 本地 fixture 只接受固定 `user-admin` 等 ID，旧 Prisma/CUID 账号会导致 API 启动退出。现在 fixture 按邮箱复用旧账号的真实 ID，并保留 ID/邮箱冲突保护。
3. M1 fixture 激活配置时把审计操作者硬编码为 `user-admin`，旧库会触发 `AuditLog_operatorUserId_fkey`。现在按管理员邮箱解析真实账号 ID。
4. 本地配置原先关闭 fixture、邮箱验证绕过和 Test Console，文档凭据无法保证可重复。当前本地配置已启用这些非生产控制，并使用已知 fixture 密码。
5. `M1_ACTIVE` 原先在新库中先查审计管理员、后创建 fixture 账号；全新数据库会启动失败。现在先幂等创建/恢复账号，再用真实管理员 ID 激活配置；空 PostgreSQL 隔离启动已验证通过。
6. Player Web 的固定底部导航覆盖了 1440 桌面的“下一步”按钮，导致真实浏览器点击被拦截。桌面布局已移到右下角，移动和平板仍保持底部导航；1440 回归已通过。
7. `stack-deploy.sh` 原先只等待 `/api/health`。进程健康可以早于官方 World 导入和本地 fixture 完成，P0 smoke 因而可能在账号尚未就绪时登录并得到 401。现在改为等待 `/actuator/health/readiness`，并以测试锁定“readiness 仍为 503 时不得开始 P0”；HTTP 等待同时增加连接和总时长上限，避免端口已连接但不响应时无限挂起。

## 当前已实现能力

以下判断基于当前 Java 源码、迁移、测试和本轮运行证据，不等于全部达到公开上线质量。

- Java `/api/v1` 认证：注册、登录、refresh、logout、me、邮箱验证与本地绕过。
- Account：资料、状态、角色分配、会话管理、管理员支持操作。
- 权限与菜单：固定 Permission、多角色并集、客户端菜单投影、后端授权边界。
- Adventure：草稿、Opening、Intent、Turn、Generation Attempt、取消、恢复、规则校验和 SSE 状态流。
- World：官方版本、自定义 World、上传、发布审核和 Safety Block。
- Quota：方案版本、窗口、预占、Usage、Adjustment 和管理员治理接口。
- Generation Governance：Model Profile、Provider Route、Generation Policy、诊断接口。
- Admin：账号支持、冒险诊断、配额、配置、生成、内容、安全、审计、访问控制和 Test Console 的基础页面/接口。
- 本地运行：PostgreSQL、Redis、MinIO、pgAdmin、Java API、Player Web、Admin Web。

## 未完成或证据不足

### P0：必须先完成

- `stack-deploy.sh` 退出后 API/Web/Admin 的持续存活需要在用户真实终端做一次验收；Codex 执行环境会回收后台子进程，不能据此判断脚本在普通终端的行为。
- [x] Admin Console 真实浏览器 smoke：`npm run test:e2e:admin:real` 会先确认 Java health，再验证登录、refresh、菜单、账号、冒险和 Test Console，并拒绝登录后的 401/403/5xx、API 网络失败和页面空白。
- legacy replay 已固化为 `npm run test:p0:legacy-db-replay`：tracked Prisma `0_init` 在随机 loopback/tmpfs PostgreSQL 中由 V1 接管并升级到 V32，10 类 durable fixture 保留，第二次运行幂等。真实历史环境的其他 Prisma `db push` 时点仍需各自的脱敏 dump 才能验证。
- DeepSeek P0 短旅程命令已经覆盖 Opening、Choice、FreeText、Usage、Draft 创建响应丢失恢复、请求失败后的显式取消以及 Provider/Authentication Session 清理顺序。runner 会预声明唯一 Provider revision、Adventure UUID 和三个 command ID；服务端以 tombstone、在途取消和禁止 revision 重用封住晚到 PUT/ABA。默认请求超时 110 秒，无法确认 Attempt 终态时严格延后清理。命令默认仍保持 `NOT_RUN`，本轮没有真实 Key，因此 P0-D 尚未完成，还需要在真实 DeepSeek 下执行并验收取消和失败恢复。
- [x] `stack-deploy.sh` 打包仍跳过全量 Maven 测试，但部署前默认先运行约两至三秒的 `test:p0:unit`；部署后再运行真实 P0 smoke。两层门禁职责不同，均不重复执行全部 Testcontainers。
- 当前 P0 smoke 已纳入 `stack-deploy.sh`，默认校验 10 个官方 World；可通过 `P0_EXPECTED_WORLD_CODES` 和 `RUN_P0_SMOKE` 覆盖或关闭。

### P1：基础正确性

- legacy migration replay 已固化为独立、可重复、使用临时 PostgreSQL 的 CI/本地命令；运行与证据边界见 `docs/migration/legacy-database-replay.md`。
- 将 fixture 的旧 ID 兼容补成永久回归测试。
- [x] Permission、Menu、前端 route/action 和后端 endpoint 的 drift gate 已实现：`npm run test:access-drift` 交叉检查 Player/Admin surface、Flyway 菜单最终状态、可静态识别的 Java Controller Permission、提交的 OpenAPI 和前端调用定义；同一 CI 中的 `OpenApiContractTest` 保证每个 Java endpoint 恰好一个访问策略，Role 组合的运行时有效权限仍由 PostgreSQL 集成测试覆盖。
- 对真实 Provider 验证超时、取消、迟到结果丢弃、幂等 commandId 和恢复执行。
- 验证 Quota Reservation 在成功、失败、取消、超时后的守恒。
- [x] SSE 客户端断开后的二次异常已修复：传输写失败不再二次发送或调用 `completeWithError`，已提交的 SSE 异步错误分发也不会构造 JSON 错误信封；真实 HTTP 在收到首事件后断连的 PostgreSQL/Testcontainers 回归测试通过 5/5，未再出现 `HttpMessageNotWritableException`。

### P2：治理与运维完整性

- 完成 Admin 各工作区的真实工作流验收和响应式布局。
- Jenkins、Grafana、pgAdmin、MinIO 只保留状态摘要和 allowlisted 跳转，不在 Admin 内执行外部服务操作。
- 完成审计、指标、结构化日志、告警和恢复演练。
- 完成配置版本发布、回退、重新激活和 step-up 的端到端验收。

### P3：发布后扩展

- 移动 Web 完整设备矩阵和无障碍检查。
- M3 完成后再评估 PWA、Capacitor、React Native 或原生 App，不在当前基础恢复阶段并行开发 App。

## 新执行顺序

### Gate 0：每次开始前，目标 30 秒内

1. Docker 基础容器 healthy。
2. Flyway validate/migrate 成功。
3. `/api/health` 200。
4. 管理员登录 200。
5. Player Web 代理登录 200。

任何一步失败都停止领取新 Issue，直接修复该失败。

### Gate 1：每个纵向切片

每个切片必须同时包含 schema、Java、OpenAPI/client、Web/Admin、Permission/Menu 和最小回归测试。禁止只实现 Controller、只实现页面或只补迁移后就标记完成。

### Gate 2：合并前

按风险分层运行：

- 快速层：编译、单测、契约、shell syntax、前端 build。
- 数据层：PostgreSQL/Flyway focused integration。
- 旅程层：受影响的 Playwright 视口，不默认每次跑全部 4 个视口。
- 里程碑层：全量 Maven、Player/Admin E2E、真实 Provider 和部署演练。

## 可并行任务划分

| 任务 | 目标 | 验收 | 依赖 |
| --- | --- | --- | --- |
| P0-A | 真实终端 stack 持续运行 | 脚本退出后 3000/5173/5174 均存活，status/stop 可用 | 无 |
| P0-B | Admin 浏览器 smoke | 已于 2026-07-21 通过：登录、refresh、菜单、账号、冒险、Test Console 无登录后 401/403/5xx 或空白 | P0-A |
| P0-C | legacy DB replay | 已完成：tracked Prisma `0_init` 隔离升级到 V32，全程无手工改表，第二次重跑幂等 | 无 |
| P0-D | 真实模型链路 | 部分完成：短旅程及假服务已覆盖 Opening、Choice、FreeText、Usage、显式取消和失败清理编排；仍需使用新 Key 做真实执行与故障验收 | P0-A、真实 Provider 凭据 |
| P1-A | fixture 回归 | 旧 CUID 管理员可恢复且冲突账号拒绝 | 无 |
| P1-B | access drift gate | 已完成：页面、菜单、API、Permission 映射由 `npm run test:access-drift` 自动检测未知、孤儿和重复漂移，并已接入 CI | P0-B |
| P1-C | generation invariants | 幂等、取消、迟到结果、Reservation 守恒 | P0-D |
| P1-D | SSE 断连错误收口 | 已完成：已提交 SSE 不再进入普通 JSON writer，真实断连回归 5/5 | 无 |

P0-A/P0-C/P1-A 可以并行；P0-B 依赖稳定 stack；P0-D 依赖真实 Provider 配置。完成 P0 后再恢复新的治理 Issue。

## 风险边界

- 当前 4 个 Player E2E、DeepSeek 脚本单测和短旅程结构证明确定性 Java 玩家链路及客户端编排存在，不证明真实 DeepSeek 已被调用；默认命令的 `NOT_RUN` 必须按“未执行”解释。
- 当前本地数据库和 tracked Prisma `0_init` replay 已升级到 V32；这仍不证明缺少脱敏 dump 的任意历史 `db push` 时点都能无人工干预升级。
- Admin 关键页面的 real-API smoke 通过，只证明当前本地 fixture 管理员下的登录、会话恢复和页面读取链路；不证明所有治理写操作和权限组合已验收。
- Redis、MinIO 和模型服务应按能力降级；PostgreSQL 仍是唯一 readiness-critical dependency。

## 已记录的后续需求

“预设广场”已拆成 `.scratch/java-backend-rebuild/issues/32-preset-world-plaza.md`，当前保持 `needs-triage`，不与 P0 修复混做。本轮只把旧前端十类预设恢复为 Git 管理的官方 World manifest，解决登录后没有可玩场景的 P0 问题；这不等于广场已经实现。后续目标仍是让玩家和管理员都能上传、私用、提交公开审核，并让通过安全检查和发布审核的版本进入同一目录；管理员身份不能绕过审核。

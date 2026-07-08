# Java 后台迁移设计

## 目标

将 Interactive Narrative Tavern 的后台从当前 NestJS 服务迁移到 Java 后台，同时修复企业级架构审核中发现的问题。目标形态是一个生产化取向、可本地部署、可长期维护的 Spring Boot 模块化单体。

迁移过程中必须保留现有前端体验，并在后端逐模块替换时尽量保持当前 API 行为稳定。

## 技术决策

先采用 Java 模块化单体。

- 后端运行时：Java 21
- 应用框架：Spring Boot 3
- 构建工具：Maven
- 持久层：MyBatis Plus
- 认证与权限：Sa-Token
- 数据库：第一轮迁移保留 PostgreSQL
- 缓存：Redis
- 对象存储：MinIO
- API 文档：springdoc-openapi
- 部署方式：保留现有 Docker Compose 和一键本地部署形态

这个选择符合当前目标：让项目更适合 Java 企业环境维护，同时避免过早引入微服务复杂度。

## 非目标

第一轮 Java 迁移不拆微服务。网关、服务注册、分布式链路追踪基础设施、每个服务独立数据库归属等内容都延后处理。

第一轮不重做前端产品流程。React、Zustand 和当前页面级交互模型继续保留。

第一轮不强制切换数据库引擎。PostgreSQL 继续作为事实数据源，让 Java 后台可以基于当前数据模型做验证。如果后续企业部署环境要求 MySQL，再单独规划 PostgreSQL 到 MySQL 的迁移。

## 当前上下文

当前仓库包含：

- 仓库根目录下的 React + Vite 前端。
- `apps/admin` 下的管理端前端。
- `apps/api` 下的 NestJS 后台。
- `prisma/schema.prisma` 下的 Prisma schema。
- `infra/` 下的 Docker 本地基础设施。
- `scripts/` 下的本地栈脚本。
- `config/local-stack.env` 作为本地单一配置源。

现有 NestJS 后台已经沉淀了一些有价值的产品能力：认证、会话、配额、世界模板、上传、审计日志、LLM 路由、健康检查和初始 ops-console API。Java 迁移应保留这些产品表面能力，同时替换实现并收紧企业级边界。

## 为什么迁移

NestJS 对原型阶段是可用的，但它不是用户目标维护环境下的最佳长期选择。在许多国内企业团队里，Java/Spring 更容易招聘、评审、交接和运维。它也更适合项目后续方向：认证、权限、审计轨迹、配额、后台管理、部署记录和未来报表。

这次迁移也是修复架构债的合适时机，否则这些问题会被继续带到后续开发里：

- 请求 DTO 是 TypeScript interface，没有运行时校验。
- 认证逻辑在 Controller 中重复手动调用，没有集中在 Guard 或注解里。
- 错误码还不是稳定的业务契约。
- ops 接口和 dev 辅助接口需要更严格的边界。
- 配额检查和配额扣减对多用户并发来说不够原子。
- 已经有日志和健康检查，但还需要结构化、依赖感知的企业级行为。
- 前端错误处理还没有保留后端业务错误码。

## 迁移策略

新建 Java 后台目录：

```text
apps/server-java
```

迁移期间保留 `apps/api` 下的 NestJS 后台作为临时参考实现。Java 服务暴露兼容的 `/api/...` 路由，让前端可以用最少的请求形态改动完成切换。

迁移按垂直模块切片推进。每个切片都要移植当前行为，并在该模块内修复已知架构问题，完成后才算迁移完成。

## 目标架构

Java 后台是一个可部署应用，内部采用清晰模块边界。

```text
apps/server-java
  pom.xml
  src/main/java/com/intavern
    TavernServerApplication.java
    common/
    config/
    security/
    auth/
    user/
    game/
    world/
    upload/
    quota/
    audit/
    ops/
    llm/
    task/
  src/main/resources
    application.yml
    mapper/
```

### 模块职责

`common`

- API 响应封装
- 业务错误码
- 全局异常处理
- 参数校验错误格式化
- traceId 传递
- 分页类型
- 请求上下文工具

`config`

- 类型化应用配置
- 环境变量校验
- Redis、MinIO、OpenAPI、CORS 和 Web 配置
- 启动时检查必要密钥

`security`

- Sa-Token 集成
- 登录态/session 拦截器
- 权限注解
- 当前用户解析
- 公开接口白名单

`auth`

- 注册
- 登录
- refresh 或续期 session
- 登出
- 当前用户资料
- 密码哈希与校验
- 基于 Redis 的登录失败锁定

`user`

- 玩家资料
- 用户存档列表
- 管理员用户管理
- 角色和能力 payload

`game`

- 游戏会话创建
- 会话归属校验
- 会话详情和回合分页
- 追加回合
- 生成回合落库
- 终局结算

`world`

- 公开和私有世界模板查询
- 创建、更新、归档
- 可见性校验
- 公开列表缓存

`upload`

- 自定义世界上传
- MinIO 对象写入
- 上传状态查询
- payload 大小和 content-type 校验

`quota`

- 当前配额方案查询
- 原子化用量预约或扣减
- token 和回合计量
- 生成失败时回滚或释放配额

`audit`

- 面向内部模块的审计日志写入 API
- 管理员审计查询 API
- 操作常量和 requestId 绑定

`ops`

- 受保护的 ops-console API
- pipeline run 记录
- release 记录
- deployment 记录
- 后续 Jenkins 或脚本同步集成

`llm`

- OpenAI 兼容 chat completion 客户端
- 流式生成
- 熔断器
- 并发控制
- 请求和响应日志
- 结构化响应校验

`task`

- 定时清理
- 过期 session 清理
- 后续后台任务

## API 兼容性

Java 后台应保持这些路由组稳定：

```text
/api/auth/*
/api/users/*
/api/sessions/*
/api/world-templates/*
/api/uploads/*
/api/audit-logs/*
/api/ops-console/*
/api/health
/api/ready
```

前端不应需要大规模重写路由。API 兼容性是每个迁移模块的验收标准之一。

开发态 bootstrap 路由不应留在最终架构中：

```text
/api/dev/bootstrap-user
```

迁移期间可以临时在 development profile 下实现它，但在 `spring.profiles.active=prod` 时必须不可用。

## 响应契约

所有非流式 Java API 返回稳定响应封装：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {},
  "traceId": "request-trace-id",
  "timestamp": 1783420800000
}
```

分页返回：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "items": [],
    "pagination": {
      "page": 1,
      "limit": 20,
      "total": 0,
      "totalPages": 0
    }
  },
  "traceId": "request-trace-id",
  "timestamp": 1783420800000
}
```

错误返回同样的外层结构，并使用稳定业务错误码：

```json
{
  "code": "AUTH_INVALID_CREDENTIALS",
  "message": "Invalid email or password.",
  "data": null,
  "traceId": "request-trace-id",
  "timestamp": 1783420800000
}
```

前端 API client 必须保留后端返回的 `code`，不能把所有 HTTP 失败都压成通用客户端错误码。

## 错误码域

使用清晰的错误码前缀：

- `AUTH_*`
- `USER_*`
- `SESSION_*`
- `WORLD_*`
- `UPLOAD_*`
- `QUOTA_*`
- `LLM_*`
- `OPS_*`
- `VALIDATION_*`
- `SYSTEM_*`

Java 后台应保留可读的错误消息，但前端逻辑必须根据 `code` 分支，而不是根据 message 文本分支。

## 认证和权限模型

认证迁移分两层处理：登录态事实源使用当前数据库 `"AuthSession"`，权限表达和后续注解能力可以接入 Sa-Token。Phase 1 不允许让 Sa-Token 签发、存储或校验本系统 token；具体边界见 `docs/migration/java-auth-session-decision.md`。

必需能力：

- 创建登录 session
- 当前用户查询
- 登出和 token 失效
- 角色检查
- 权限检查
- 公开接口白名单
- 管理员接口保护
- Controller 中注入当前用户

当前 NestJS 中重复的 `authenticateAccessToken(extractBearerToken(...))` Controller 模式不能复制到 Java。Controller 应通过注解和拦截器声明认证需求。

ops-console API 和 audit-log API 从一开始就必须要求管理员权限。

## 数据访问设计

使用 MyBatis Plus mapper 和 service 类。

建议每个模块采用以下包结构：

```text
auth/
  controller/
  service/
  mapper/
  entity/
  dto/
  vo/
```

Entity 映射当前数据库表。DTO 表示入参请求。VO 表示 API 响应。不要把持久化 entity 直接暴露成 API 响应。

### 命名策略

当前 Prisma schema 使用 camelCase 模型字段，实际数据库表名和字段名以 Prisma migration 输出为准。Java 迁移在写 mapper 前必须先核对真实数据库列名。Mapper XML 或 MyBatis Plus 表注解必须和真实表名、字段名完全一致。

## 数据库迁移策略

第一版 Java 复用现有 schema 和数据。这能降低迁移风险，并让两个后台有共同验证目标。

只有在修复已验证架构问题时才允许改 schema。例如：

- 为实际 Java 查询模式新增必要索引。
- 为 Java 认证设计新增必要 token/session 字段。
- 为企业运维新增必要审计详情。
- 如果原子配额设计需要持久化，新增配额预约字段。

数据库迁移应逐步从 Prisma 管理假设转向由 Java 后台拥有的 SQL migration 脚本。在 NestJS 和 Java 重叠期间，每个新 schema 变更都必须明确归属。

本方案在 Phase 0 后新增 Phase 0.5：用 Flyway 接管 baseline 和后续 schema 变更。Phase 1 之后的执行计划不得再用 Prisma push 修补数据库；本地和部署链路统一调用 `scripts/db-migrate-java.sh`。

## 模块迁移顺序

### Phase 0：Java 基础骨架

创建 `apps/server-java`，包含：

- Spring Boot 应用骨架
- Maven 构建
- 健康检查接口
- 配置绑定和校验
- 全局响应和异常处理
- traceId filter
- OpenAPI 配置
- 数据库、Redis 和 MinIO 客户端
- Dockerfile 和本地栈集成

验收标准：

- Java 服务可通过本地配置启动。
- `/api/health` 验证应用和数据库可达。
- `/api/ready` 报告依赖就绪状态。
- `mvn test` 通过。

### Phase 0.5：数据库迁移归属

在认证迁移前完成：

- Java/Flyway 依赖
- `V1__baseline_from_prisma_schema.sql`
- 必要增量 migration
- `scripts/db-migrate-java.sh`
- `stack-deploy.sh` 的 Java runtime migration 入口

验收标准：

- 空库可由 Java/Flyway 创建 schema。
- 已有开发库可由 Flyway 接管且不删除数据。
- Phase 1-7 不再要求执行 Prisma push。

### Phase 1：认证和用户

实现：

- 注册
- 登录
- refresh 或 session 续期
- 登出
- 当前用户
- 管理员 guard
- 用户存档列表壳
- 仅 development profile 可用的开发态 bootstrap

同步修复：

- auth DTO 运行时校验
- Redis 支撑的登录失败锁定
- 稳定 auth 错误码
- 生产环境不暴露 dev helper
- Controller 不手动解析 token

验收标准：

- 现有前端可以接入 Java 完成认证。
- 管理员接口拒绝非管理员用户。
- 前端 client 能保留后端 auth 业务错误码。

### Phase 2：游戏会话持久化

实现：

- 创建会话
- 查询用户会话列表
- 查询会话详情
- 追加回合
- 终局结算
- 删除会话
- 归属校验
- 回合分页

同步修复：

- 请求 DTO 校验
- 一致的分页响应
- character/session/turn 写入的事务边界
- 重复或非法状态流转用业务错误处理

验收标准：

- 现有存档和恢复流程可以接入 Java。
- 用户不能读取、修改或删除他人的会话。
- Java 响应可以映射回现有前端 store 结构。

### Phase 3：LLM 和配额

实现：

- chat completion
- 流式 completion
- LLM 请求日志
- 熔断器
- 并发保护
- 响应 JSON 校验
- 配额检查和原子化用量流程

同步修复：

- 配额扣减不能再是松散的先查后写。
- 生成失败不能错误消耗配额。
- 畸形 LLM 输出需要重试或明确失败错误码。
- prompt 和 response 日志避免泄漏密钥。

验收标准：

- 生成回合可以正确持久化。
- 并发请求下配额限制仍然有效。
- 流式错误可以向前端输出结构化事件。

### Phase 4：世界模板、上传、审计、运维

实现：

- 公开世界模板列表和详情
- 私有世界创建、更新、归档
- 自定义世界上传
- 上传状态查询
- 审计日志写入和管理员查询
- 受保护的 ops-console overview、pipelines、releases、deployments

同步修复：

- 世界可见性规则集中处理。
- 公开列表缓存有明确 TTL 和失效策略。
- 上传大小和 content type 被强制校验。
- 审计查询仅管理员可访问。
- ops-console API 仅管理员可访问。

验收标准：

- 公开世界浏览在预期情况下可匿名访问。
- 私有世界和上传记录受 owner 保护。
- 管理员操作不能被公开访问。

### Phase 5：切流和移除 NestJS

完成：

- 本地代理和脚本切到 Java 服务。
- Docker Compose 生产服务切到 Java。
- NestJS runtime 从部署中退役。
- Java parity 验证完成前仅保留 NestJS 源码作为参考。
- Java migration 拥有 schema 变更后移除 Prisma runtime。

验收标准：

- 前端和管理端完全运行在 Java API 上。
- 本地栈部署不再需要 NestJS。
- CI 构建 Java 后台、前端和管理端。

## 迁移和重构规则

每个迁移模块都必须同时包含行为对齐和架构修复。

不要为了速度把已知 NestJS 弱点照搬到 Java。一个模块只有同时具备以下条件，才算迁移完成：

- 请求校验
- 稳定业务错误码
- 声明式认证或明确公开访问
- 多写入操作具备事务边界
- trace-aware 日志
- 覆盖成功路径和关键失败路径的测试

这条规则保证迁移和修复同步推进，而不是做出第二个带着相同架构债的后台。

## 前端集成

前端继续使用 React + Vite。

必要前端调整：

- 在 `ApiError` 中保留后端错误 `code`。
- 处理新的响应 envelope。
- 正常流程移除对 `/api/dev/bootstrap-user` 的依赖。
- 后端迁移期间保留现有 Zustand state shape。
- auth 和 session 的 Java parity 稳定后，再拆分 store。

拆分 store 有价值，但优先级低于后端迁移、认证边界和错误码一致性。

## 部署设计

保留 local-first 栈形态：

```text
config/local-stack.env
  -> scripts/render-stack-config.sh
  -> infra/env/*
  -> apps/server-java application config
  -> scripts/stack-deploy.sh
```

新增 Java 服务配置渲染。切流前不要移除当前 NestJS 配置渲染。

本地栈在迁移期间应支持一次只运行一个 active API target：

- `API_RUNTIME=nestjs`
- `API_RUNTIME=java`

最终状态会移除 `nestjs` active deployment，但迁移期间保留切换能力可以让验证更安全。

## 测试策略

使用分层测试：

- service 和错误处理的单元测试
- SQL 正确性的 mapper 测试
- 在可行情况下使用 PostgreSQL 和 Redis 的集成测试
- 迁移接口的 HTTP contract test
- 接入 Java 后台的前端 smoke test

每个迁移模块的最低 contract 覆盖：

- 成功路径
- 参数校验失败
- 未登录访问
- 无权限访问
- 资源不存在
- 适用场景下的归属不匹配

## 重新审核清单

开始实现前，用这些问题重新审核设计：

- Java 后台是否仍然是模块化单体，而不是滑向过早微服务？
- 每个迁移阶段是否都有清晰验收边界？
- 方案是否尽量保留现有前端路由和 payload？
- 每个已知架构问题是否都有对应修复阶段？
- dev-only 和 ops-only 接口是否被正确隔离？
- 部署方案是否保留一键本地栈？
- NestJS 到 Java 重叠期间 schema 归属是否清晰？
- 用户是否可以停在 Phase 2，仍然获得可用的本地产品？

## 风险和缓解

风险：完整重写破坏现有前端行为。

缓解：保留 NestJS 作为参考实现，直到 Java 按模块完成 parity 验证。

风险：Java 迁移变成过宽的重新设计。

缓解：保留 `/api/...` 路由组和现有产品行为，在每个迁移模块内部修复架构。

风险：Prisma 和 Java 共存期间 schema 归属混乱。

缓解：初期复用现有 schema，并把每个 schema 变更记录为明确的 Java migration 决策。

风险：认证行为变化破坏当前本地工作流。

缓解：迁移期保留 dev-profile bootstrap，然后在生产切流前移除前端对它的依赖。

风险：配额和 LLM 流式能力比标准 CRUD 更难迁移。

缓解：先迁移认证和 session，再把 LLM 和 quota 放在一起迁移，并围绕生成、流式错误和配额计量建立 contract test。

## 最终验收标准

迁移完成需满足：

- `apps/server-java` 是唯一部署后台。
- 前端和管理端运行在 Java API 上。
- 本地和生产栈启动不再需要 NestJS。
- 核心路由保持行为兼容，或有明确记录的前端兼容改动。
- 生产环境不暴露 dev helper 接口。
- ops 和 audit API 要求管理员权限。
- 业务错误使用稳定错误码，前端能保留这些错误码。
- 配额计量具备足够支持多用户场景的原子性。
- 健康检查分别报告数据库、Redis、MinIO 和 LLM 就绪状态。
- 本地部署仍然由单一配置文件一键启动。

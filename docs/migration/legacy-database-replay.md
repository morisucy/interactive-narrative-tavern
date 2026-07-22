# Legacy 数据库隔离重放

## 目标

`npm run test:p0:legacy-db-replay` 用于证明仓库中有明确来源的 Prisma legacy baseline 可以在没有人工改表的前提下，由当前 Java JAR 和 Flyway 升级到最新 migration，并且可重复执行。

该命令是迁移门禁，不是生产数据库迁移入口，也不接受数据库 URL、容器名或现有 Compose 配置。

## Baseline 定义

当前唯一可由仓库独立验证的 legacy baseline 是：

- `prisma/migrations/0_init/migration.sql`
- 对应的 Java 接管基线：`apps/server-java/src/main/resources/db/migration/V1__init_schema.sql`
- 2026-07-21 验证时两个文件逐字一致，SHA-256 均为 `a0a63a40d2928ddd729c13dbe26b3b7485c96b41b8f2cf03e6239a1a728529de`

脚本会在运行前再次比较内容和哈希。一旦二者发生漂移，重放立即失败，不会猜测 baseline。

## 隔离边界

脚本固定执行以下安全策略：

- 创建名称随机、带本次 UUID 标签的 `postgres:16-alpine` 容器。
- PostgreSQL 只绑定随机 `127.0.0.1` 端口。
- 数据目录使用容器 tmpfs，不创建或复用 Docker volume。
- 不读取 `DATABASE_URL`、`config/local-stack.env` 或当前 Compose PostgreSQL。
- 不接受外部数据库参数。
- Java migration 子进程只继承运行 Java 所需的最小环境变量，并显式丢弃
  `SPRING_FLYWAY_URL`、`SPRING_APPLICATION_JSON`、JVM 注入参数等外部配置覆盖。
- 清理前重新校验容器标签，只删除本次脚本创建的容器。
- `SIGINT`、`SIGTERM`、成功和失败路径都会进入同一清理流程。
- 使用 `--pull=never`，避免验证过程中隐式访问镜像仓库；本机或 CI 必须预先存在 `postgres:16-alpine`。

因此该命令不会连接或修改 `intavern-postgres`。

## 验证数据

`scripts/fixtures/legacy-prisma-baseline-data.sql` 只包含虚构、不可登录的数据，覆盖：

- Prisma/CUID 形态账号和 Player Profile
- Authentication Session
- 日用量
- legacy World Template
- Character、Adventure、Turn
- LLM Request Log
- Audit Log

验证会检查这些行在 migration 后仍存在，关键文本未变化，引用关系无孤儿记录，并确认 V4 的 `accessTokenExpiresAt` 回填结果、V30 reconciliation 的幂等性、V31 Provider Request 快照字段，以及 V32 Generation Attempt 快照字段和约束。

## 使用方式

只检查 baseline、目标版本和隔离计划，不启动 Docker：

```bash
node scripts/legacy-db-replay.mjs --plan
```

运行脚本级快速测试：

```bash
npm run test:p0:legacy-db-replay:unit
```

快速测试共 4 项，包含向父进程注入恶意 Flyway、Spring JSON 和 JVM 参数时，
Java 子进程仍只能使用随机 loopback PostgreSQL 的隔离回归。

执行完整隔离重放：

```bash
npm run test:p0:legacy-db-replay
```

完整命令会：

1. 校验 baseline 与 migration 集合在构建前后没有漂移。
2. 构建当前 Java JAR。
3. 在临时 PostgreSQL 加载 Prisma `0_init` 和 legacy fixture。
4. 显式以 Flyway V1 接管，并执行 V2 到动态发现的最新版本。
5. 校验 migration history、必需表、字段、索引、数据和引用完整性。
6. 在同一数据库再次运行 Java migration-only，证明无新增 migration、无数据变化。
7. 删除临时容器。

## 2026-07-21 验证证据

- 目标版本：V32
- Flyway history：32 行，其中 V1 为 BASELINE，V2-V32 为成功 migration
- 首次执行：V2-V32 共 31 个增量 migration 成功
- 隔离 PostgreSQL：16.14；完整重放耗时约 14 秒
- durable fixture：10 类数据全部保留
- Authentication Session：`accessTokenExpiresAt` 非空并按 V4 规则回填
- 引用完整性：Character、Adventure、Turn 孤儿数均为 0
- 第二次执行：schema up to date，验证结果与第一次完全一致
- 临时存储：tmpfs
- 当前 Compose 栈：未读取、未连接、未修改

## 证据边界

本门禁证明的是仓库中已提交的 Prisma `0_init` baseline，不等于任意历史数据库快照都能直接升级。

当前 `prisma/schema.prisma` 中存在后来通过 schema 变更加入、但未记录在 `0_init` migration 中的字段。若要证明某台真实旧库或某个 Prisma `db push` 时点也能升级，必须先取得该时点的脱敏 schema/data dump，并把它作为新的、版本明确的 fixture 单独重放；不能用当前开发库或手工改表替代该证据。

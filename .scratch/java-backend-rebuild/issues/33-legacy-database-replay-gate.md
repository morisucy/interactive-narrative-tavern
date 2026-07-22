Status: ready-for-human
Implementation: complete
Milestone: M1

# 固化 legacy 数据库隔离重放门禁

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

为 P0-C 增加可重复的 legacy migration replay：使用仓库中来源明确的 Prisma `0_init` 作为 baseline，在完全隔离的临时 PostgreSQL 中保留代表性 durable data，通过当前 Java JAR 重放到最新 Flyway，并验证第二次运行幂等。命令不得读取或修改当前 `intavern-postgres`。

## Acceptance criteria

- [x] Baseline 固定为 `prisma/migrations/0_init/migration.sql`，并在运行时证明它与 Flyway V1 逐字一致。
- [x] 使用唯一容器、随机 loopback 端口和 tmpfs，不复用 Compose、数据库 URL或 volume。
- [x] fixture 覆盖 CUID 账号、Profile、Session、Usage、World、Character、Adventure、Turn、LLM Log 和 Audit Log。
- [x] Flyway 以 V1 接管并动态迁移到最新版本；2026-07-21 实际验证达到 V32。
- [x] migration 后验证关键数据、AuthSession 回填、新表/字段/索引和零孤儿记录。
- [x] 对同一临时数据库执行第二次 migration，schema history 和 durable data 均不变化。
- [x] 成功、失败和中断都只清理带本次 ownership 标签的容器。
- [x] 根 `package.json` 暴露快速测试和完整 P0 replay 命令。
- [x] 中文运行文档明确证据和适用边界。

## Implementation notes

- 新增 `scripts/legacy-db-replay.mjs`，不接受外部目标参数。
- 新增 `scripts/fixtures/legacy-prisma-baseline-data.sql`，其中密码字段不是可用凭据。
- 新增 `scripts/legacy-db-replay.test.mjs`，覆盖 baseline 一致性、migration 版本处理和 loopback 端口约束。
- 首次实跑发现 `pg_isready` 会在 PostgreSQL entrypoint 创建自定义数据库前成功；readiness 已改为对目标数据库实际执行 `SELECT 1`，完整重跑通过。

## Verification notes

- `npm run test:p0:legacy-db-replay:unit`：4/4 通过，包含外部 Spring/Flyway/JVM 覆盖隔离。
- `node scripts/legacy-db-replay.mjs --plan`：识别 baseline V1、目标 V32、32 个版本。
- `npm run test:p0:legacy-db-replay`：V2-V32 共 31 个增量 migration 成功，Flyway history 32 行；10 类 durable fixture 保留；第二次运行无变化。
- 验证容器使用随机 `127.0.0.1` 端口和 tmpfs，结束后删除。

## Evidence boundary

仓库没有真实历史环境的脱敏 dump。本 Issue 不声称任意 Prisma `db push` 时点或未知手工漂移的数据库都已验证；这类时点必须先形成来源明确的新 fixture，再加入独立 replay 场景。

## Blocked by

None.

# Java 后台 Phase 0.5 数据库迁移归属实施计划

> **给 agentic worker 的要求：** 实施本计划时必须使用 `superpowers:subagent-driven-development`（推荐）或 `superpowers:executing-plans`。所有步骤使用 checkbox（`- [ ]`）追踪。

**目标：** 在 Phase 1 迁移认证前，把数据库 schema 迁移归属从 NestJS/Prisma 运行链路中拆出来，由 Java/Flyway 管理基线和后续变更，避免后续阶段继续依赖 Prisma push。

**架构：** Prisma schema 只作为一次性历史输入和字段核对参考。Java 后台使用 Flyway SQL migration 管理 schema，`scripts/db-migrate-java.sh` 成为本地和部署脚本的唯一 schema 同步入口。Phase 1 之后任何新增列、索引、枚举或表，都必须以 `apps/server-java/src/main/resources/db/migration/V*.sql` 进入。

**技术栈：** Java 21、Spring Boot 3、Flyway、PostgreSQL、Maven、Docker Compose、Bash。

## 全局约束

- 本计划必须在 Phase 0 完成后、Phase 1 开始前执行。
- 不删除 `apps/api`；NestJS 仍可作为行为参考，但不能再作为 schema 迁移工具。
- 不允许在 Phase 1-7 的执行命令中继续使用 Prisma push。
- Flyway baseline 必须覆盖当前 Java 迁移需要访问的所有表、列、枚举、索引和约束。
- 如果当前开发库已由 Prisma 创建，可用 `baselineOnMigrate=true` 接管；空库必须能直接从 `V1__baseline_from_prisma_schema.sql` 建表。
- 所有后续 schema 变更必须是可审查的 SQL 文件；禁止用运行时自动同步 ORM schema。
- 不删除业务数据。

---

## 文件结构

新增文件：

- `apps/server-java/src/main/resources/db/migration/V1__baseline_from_prisma_schema.sql`：当前 PostgreSQL schema 基线。
- `apps/server-java/src/main/resources/db/migration/V2__auth_session_access_token_expires_at.sql`：仅当当前基线未包含 `"AuthSession"."accessTokenExpiresAt"` 时新增。
- `scripts/db-migrate-java.sh`：Java/Flyway migration 入口。
- `docs/migration/java-database-migration-notes.md`：迁移归属和生成方式说明。

修改文件：

- `apps/server-java/pom.xml`：增加 Flyway 依赖和 Maven plugin。
- `apps/server-java/src/main/resources/application.yml`：增加 Flyway 配置。
- `scripts/stack-deploy.sh`：`API_RUNTIME=java` 时调用 `scripts/db-migrate-java.sh`。
- `docs/superpowers/specs/2026-07-07-java-backend-migration-design.md`：补充 Phase 0.5。
- Phase 1-7 计划：所有 schema 同步命令改为 `bash scripts/db-migrate-java.sh config/local-stack.env`。

---

## Task 1：接入 Flyway

**文件：**

- 修改：`apps/server-java/pom.xml`
- 修改：`apps/server-java/src/main/resources/application.yml`

**接口：**

- 消费：Phase 0 的 datasource 配置。
- 产出：Java 后台可通过 Flyway 管理数据库 schema。

- [ ] **Step 1：增加 Flyway 依赖和插件**

在 `apps/server-java/pom.xml` 增加：

```xml
<dependency>
  <groupId>org.flywaydb</groupId>
  <artifactId>flyway-core</artifactId>
</dependency>
<dependency>
  <groupId>org.flywaydb</groupId>
  <artifactId>flyway-database-postgresql</artifactId>
</dependency>
```

在 `<build><plugins>` 增加 Flyway Maven plugin，并使用 `flyway.url`、`flyway.user`、`flyway.password` 命令行参数注入连接信息。

- [ ] **Step 2：增加 Spring Flyway 配置**

在 `application.yml` 合并：

```yaml
spring:
  flyway:
    enabled: ${SPRING_FLYWAY_ENABLED:true}
    locations: classpath:db/migration
    baseline-on-migrate: ${SPRING_FLYWAY_BASELINE_ON_MIGRATE:false}
```

本地脚本可以在接管已有 Prisma 库时临时传入 `SPRING_FLYWAY_BASELINE_ON_MIGRATE=true`，但提交的默认值保持 `false`。

---

## Task 2：生成并提交 Java baseline SQL

**文件：**

- 新增：`apps/server-java/src/main/resources/db/migration/V1__baseline_from_prisma_schema.sql`
- 可选新增：`apps/server-java/src/main/resources/db/migration/V2__auth_session_access_token_expires_at.sql`
- 新增：`docs/migration/java-database-migration-notes.md`

**接口：**

- 消费：当前 PostgreSQL schema、`apps/api/prisma/schema.prisma`。
- 产出：Java-owned baseline SQL。

- [ ] **Step 1：从真实库导出 schema 基线**

优先从当前 PostgreSQL 真实库导出 schema-only SQL，再人工核对 Prisma schema：

```bash
docker compose -f infra/docker-compose.yml up -d postgres
docker exec intavern-postgres pg_dump -U intavern -d intavern --schema-only --no-owner --no-privileges > apps/server-java/src/main/resources/db/migration/V1__baseline_from_prisma_schema.sql
```

如果本地库不是可信基线，可以使用 Prisma diff 生成一次性草稿，但最终提交物必须是 Java 目录下的 SQL migration，不再让后续计划调用 Prisma push。

- [ ] **Step 2：核对认证必需列**

确认 baseline 包含：

```sql
"AuthSession"."sessionTokenHash"
"AuthSession"."refreshTokenHash"
"AuthSession"."expiresAt"
"AuthSession"."accessTokenExpiresAt"
"AuthSession"."lastActiveAt"
```

如果缺少 `"accessTokenExpiresAt"`，新增 `V2__auth_session_access_token_expires_at.sql`：

```sql
ALTER TABLE "AuthSession"
  ADD COLUMN IF NOT EXISTS "accessTokenExpiresAt" TIMESTAMP(3);
```

- [ ] **Step 3：记录迁移归属**

`docs/migration/java-database-migration-notes.md` 必须说明：

- Prisma schema 仅作为历史参考。
- Java/Flyway 是 Phase 1 之后唯一 schema 变更入口。
- `scripts/db-migrate-java.sh` 是本地部署和 CI smoke 的唯一迁移命令。
- NestJS 退役前不得删除历史 schema 参考。

---

## Task 3：创建 Java migration 脚本

**文件：**

- 新增：`scripts/db-migrate-java.sh`
- 修改：`scripts/stack-deploy.sh`

**接口：**

- 消费：`config/local-stack.env`。
- 产出：可重复执行的 Java schema 迁移入口。

- [ ] **Step 1：编写脚本**

`scripts/db-migrate-java.sh` 负责读取 env、组装 JDBC URL，并执行 Flyway：

```bash
#!/usr/bin/env bash
set -euo pipefail

ENV_FILE="${1:-config/local-stack.env}"
source "$ENV_FILE"

JDBC_URL="jdbc:postgresql://${POSTGRES_HOST:-127.0.0.1}:${POSTGRES_PORT:-5432}/${POSTGRES_DB:-intavern}"

mvn -f apps/server-java/pom.xml \
  -Dflyway.url="$JDBC_URL" \
  -Dflyway.user="${POSTGRES_USER:-intavern}" \
  -Dflyway.password="${POSTGRES_PASSWORD:-intavern_local_dev}" \
  -Dflyway.baselineOnMigrate="${SPRING_FLYWAY_BASELINE_ON_MIGRATE:-false}" \
  flyway:migrate
```

- [ ] **Step 2：接入部署脚本**

`scripts/stack-deploy.sh` 在 `API_RUNTIME=java` 时必须先运行：

```bash
bash scripts/db-migrate-java.sh "$ENV_FILE"
```

NestJS runtime 可以继续保留 legacy Prisma 路径，但 Java runtime 不得调用 Prisma。

---

## Task 4：验证

- [ ] **Step 1：空库验证**

清空本地开发库后执行：

```bash
docker compose -f infra/docker-compose.yml up -d postgres
bash scripts/db-migrate-java.sh config/local-stack.env
```

预期：Flyway 成功创建 schema，`flyway_schema_history` 存在。

- [ ] **Step 2：已有库接管验证**

在已有 Prisma schema 的开发库上执行：

```bash
SPRING_FLYWAY_BASELINE_ON_MIGRATE=true bash scripts/db-migrate-java.sh config/local-stack.env
```

预期：Flyway 不删除数据，`flyway_schema_history` 记录 baseline。

- [ ] **Step 3：红线扫描**

执行：

```bash
rg -n "npm run prisma|prisma:push|prisma db push|prisma migrate" \
  docs/superpowers/plans/2026-07-08-java-backend-phase1-auth-user.md \
  docs/superpowers/plans/2026-07-08-java-backend-phase2-session-persistence.md \
  docs/superpowers/plans/2026-07-08-java-backend-phase3-llm-quota-generation.md \
  docs/superpowers/plans/2026-07-08-java-backend-phase4-content-upload.md \
  docs/superpowers/plans/2026-07-08-java-backend-phase5-admin-audit-ops.md \
  docs/superpowers/plans/2026-07-08-java-backend-phase6-seed-jobs-runtime.md \
  docs/superpowers/plans/2026-07-08-java-backend-phase7-cutover-cleanup.md
```

预期：Phase 1-7 计划无输出。若有输出，必须先替换成 `bash scripts/db-migrate-java.sh config/local-stack.env`。

同时检查 `scripts/stack-deploy.sh`：`API_RUNTIME=java` 分支不得调用 Prisma；NestJS legacy 分支可保留到 Phase 7。

---

## 验收标准

- `apps/server-java` 包含 Flyway 依赖和 baseline SQL。
- `scripts/db-migrate-java.sh` 可以在空库和已有开发库场景下验证通过。
- Phase 1-7 计划不再要求执行 Prisma push。
- Phase 7 的 NestJS 退役门禁包含“Java/Flyway 已完全接管数据库迁移”。

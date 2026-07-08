# Java 后台 Phase 6 数据初始化、定时任务与运行时完善实施计划

> **给 agentic worker 的要求：** 实施本计划时必须使用 `superpowers:subagent-driven-development`（推荐）或 `superpowers:executing-plans`。所有步骤使用 checkbox（`- [ ]`）追踪。

**目标：** 将 NestJS/Prisma seed 与定时任务迁移到 Java，完善 `stack-deploy.sh` 在 Java runtime 下的数据初始化、任务运行和健康验收。

**架构：** Java 后台保留 PostgreSQL 作为当前数据库源，使用 MyBatis XML 和 Spring Boot runner 实现幂等 seed。定时任务使用 Spring Scheduling，任务只处理 Java 已迁移的数据表。部署脚本继续以 `config/local-stack.env` 为唯一配置源，根据 `API_RUNTIME=nestjs|java` 选择 NestJS 或 Java seed/build/start 流程。

**技术栈：** Java 21、Spring Boot 3、Spring Scheduling、MyBatis Plus、PostgreSQL、Redis、Docker Compose、Bash。

## 全局约束

- 本计划必须在 Phase 0 到 Phase 5 已完成后执行。
- 不删除 `apps/api`；NestJS seed 仍保留到最终切流阶段。
- Java seed 必须幂等，多次运行不能创建重复权限、角色、菜单、quota、运维样例数据。
- Java seed 必须覆盖当前 `seed-commercial-foundation.ts` 的核心数据：Permission、RoleDefinition、RolePermission、FeatureFlag、QuotaPlan、User、UserAuthProvider、PlayerProfile、UserRoleAssignment、UserFeatureAssignment、QuotaPlanAssignment、UserQuota、AdminMenu。
- Java seed 数据明细以 `docs/migration/java-seed-data-map.md` 为验收清单，不能只迁移部分权限、菜单或默认账号。
- Java seed 必须覆盖当前 `seed-ops-console.ts` 的核心数据：DeploymentTarget、ReleaseVersion、PipelineRun、DeploymentRecord。
- Java seed 运行前必须先执行 `bash scripts/db-migrate-java.sh config/local-stack.env`，不能依赖 Prisma push 创建或修补表结构。
- 默认 admin 账号使用 `DEFAULT_ADMIN_EMAIL` 和 `DEFAULT_ADMIN_PASSWORD`。
- 默认 admin 密码必须使用 Phase 1 的 `PasswordHasher`。
- session cleanup 每小时执行一次。
- session cleanup 只把超过 72 小时未更新的 ACTIVE GameSession 标记为 ABANDONED。
- `stack-deploy.sh` 在 `API_RUNTIME=java` 时不能运行 `npm run build:api` 或启动 `apps/api/dist/main.js`。
- 如果 `.kiro/` 作为无关未跟踪目录存在，不要触碰它。

---

## 文件结构

新增 Java 文件：

- `apps/server-java/src/main/java/com/intavern/seed/config/SeedProperties.java`：seed 配置。
- `apps/server-java/src/main/java/com/intavern/seed/domain/*.java`：seed 数据定义。
- `apps/server-java/src/main/java/com/intavern/seed/persistence/SeedMapper.java`：seed mapper。
- `apps/server-java/src/main/resources/mapper/seed/SeedMapper.xml`：seed SQL。
- `apps/server-java/src/main/java/com/intavern/seed/service/CommercialFoundationSeeder.java`：商业化基础数据 seed。
- `apps/server-java/src/main/java/com/intavern/seed/service/OpsConsoleSeeder.java`：Ops 样例数据 seed。
- `apps/server-java/src/main/java/com/intavern/seed/SeedCommandLineRunner.java`：命令行 seed runner。
- `apps/server-java/src/main/java/com/intavern/tasks/SessionCleanupTask.java`：会话清理定时任务。
- `apps/server-java/src/main/java/com/intavern/tasks/persistence/TaskMapper.java`：任务 mapper。
- `apps/server-java/src/main/resources/mapper/tasks/TaskMapper.xml`：任务 SQL。

修改文件：

- `apps/server-java/src/main/resources/application.yml`：增加 seed、scheduler 开关。
- `apps/server-java/src/main/java/com/intavern/TavernServerApplication.java`：启用 scheduling。
- `config/local-stack.env.example`：增加 `API_RUNTIME`、Java seed 开关和默认 admin 配置。
- `scripts/render-stack-config.sh`：渲染 Java `.env`。
- `scripts/stack-deploy.sh`：Java runtime 下执行 Maven build、Java seed、Java start。
- `scripts/stack-status.sh`：展示 active runtime。

新增测试：

- `apps/server-java/src/test/java/com/intavern/seed/service/CommercialFoundationSeederTest.java`
- `apps/server-java/src/test/java/com/intavern/seed/service/OpsConsoleSeederTest.java`
- `apps/server-java/src/test/java/com/intavern/tasks/SessionCleanupTaskTest.java`
- `scripts/__tests__/stack-deploy-java-runtime.bats` 或 `scripts/test-stack-deploy-java-runtime.sh`

---

## Task 1：seed 配置和 mapper

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/seed/config/SeedProperties.java`
- 新增：`apps/server-java/src/main/java/com/intavern/seed/persistence/SeedMapper.java`
- 新增：`apps/server-java/src/main/resources/mapper/seed/SeedMapper.xml`
- 修改：`apps/server-java/src/main/resources/application.yml`

**接口：**

- 消费：Phase 1 `PasswordHasher`、Phase 2 `EntityIdGenerator`。
- 产出：seed 服务可使用的 upsert mapper。

- [ ] **Step 1：增加配置**

```yaml
intavern:
  seed:
    enabled: ${SEED_ENABLED:false}
    commercial-foundation-enabled: ${SEED_COMMERCIAL_FOUNDATION_ENABLED:true}
    ops-console-enabled: ${SEED_OPS_CONSOLE_ENABLED:true}
    default-admin-email: ${DEFAULT_ADMIN_EMAIL:admin@example.com}
    default-admin-password: ${DEFAULT_ADMIN_PASSWORD:admin123456}
```

- [ ] **Step 2：定义 `SeedProperties`**

```java
@ConfigurationProperties(prefix = "intavern.seed")
public record SeedProperties(
    boolean enabled,
    boolean commercialFoundationEnabled,
    boolean opsConsoleEnabled,
    String defaultAdminEmail,
    String defaultAdminPassword
) {}
```

- [ ] **Step 3：定义 mapper 方法**

`SeedMapper.java` 必须提供：

```java
int upsertPermission(...);
int upsertRoleDefinition(...);
int upsertRolePermission(...);
int upsertFeatureFlag(...);
int upsertQuotaPlan(...);
int upsertUser(...);
int upsertUserAuthProvider(...);
int upsertPlayerProfile(...);
int upsertUserRoleAssignment(...);
int upsertUserFeatureAssignment(...);
int upsertQuotaPlanAssignment(...);
int upsertUserQuota(...);
int upsertAdminMenu(...);
int upsertDeploymentTarget(...);
int upsertReleaseVersion(...);
String selectPipelineRunId(String pipelineName, String gitCommitSha);
int insertPipelineRun(...);
String selectDeploymentRecordId(String releaseVersionId, String pipelineRunId, String deploymentTargetId);
int insertDeploymentRecord(...);
```

- [ ] **Step 4：实现 upsert SQL**

所有唯一键使用 PostgreSQL `ON CONFLICT`。示例 Permission：

```xml
<insert id="upsertPermission">
  INSERT INTO "Permission" ("id", "code", "name", "module", "description", "createdAt", "updatedAt")
  VALUES (#{id}, #{code}, #{name}, CAST(#{module} AS "PermissionModule"), #{description}, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
  ON CONFLICT ("code") DO UPDATE SET
    "name" = EXCLUDED."name",
    "module" = EXCLUDED."module",
    "description" = EXCLUDED."description",
    "updatedAt" = CURRENT_TIMESTAMP
</insert>
```

AdminMenu 使用 `code` 唯一键：

```xml
ON CONFLICT ("code") DO UPDATE SET
  "name" = EXCLUDED."name",
  "path" = EXCLUDED."path",
  "icon" = EXCLUDED."icon",
  "parentId" = EXCLUDED."parentId",
  "menuType" = EXCLUDED."menuType",
  "sortNo" = EXCLUDED."sortNo",
  "requiredPermissionCode" = EXCLUDED."requiredPermissionCode",
  "isVisible" = EXCLUDED."isVisible",
  "updatedAt" = CURRENT_TIMESTAMP
```

- [ ] **Step 5：运行编译**

```bash
mvn -f apps/server-java/pom.xml -DskipTests compile
```

预期：编译通过。

- [ ] **Step 6：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/seed/config apps/server-java/src/main/java/com/intavern/seed/persistence apps/server-java/src/main/resources/mapper/seed apps/server-java/src/main/resources/application.yml
git commit -m "feat(java): add seed mapper foundation"
```

---

## Task 2：商业化基础数据 seed

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/seed/domain/*.java`
- 新增：`apps/server-java/src/main/java/com/intavern/seed/service/CommercialFoundationSeeder.java`
- 新增测试：`apps/server-java/src/test/java/com/intavern/seed/service/CommercialFoundationSeederTest.java`

**接口：**

- 消费：`SeedMapper`、`PasswordHasher`、`SeedProperties`。
- 产出：`CommercialFoundationSeeder.seed()`。

- [ ] **Step 1：定义 seed 数据类**

定义 record：

```java
public record PermissionSeed(String code, String name, String module, String description) {}
public record RoleSeed(String code, String name, String description, boolean system) {}
public record FeatureSeed(String code, String name, String category, boolean defaultEnabled, String description) {}
public record QuotaPlanSeed(String code, String name, int dailyTurnLimit, int dailyTokenLimit, int maxCharacterCount, int maxActiveSessionCount, boolean canUploadCustomWorld, boolean canUsePremiumModels) {}
public record AccountSeed(String email, String password, String nickname, String role, List<String> features) {}
public record MenuSeed(String code, String name, String path, String icon, String parentCode, String menuType, int sortNo, String requiredPermissionCode) {}
```

- [ ] **Step 2：迁移核心 seed 数据**

`CommercialFoundationSeeder` 必须包含这些权限 code：

```java
List.of(
  "auth.me.read",
  "user.read",
  "user.write",
  "role.read",
  "feature.read",
  "quota.read",
  "world.read",
  "world.write",
  "game.session.read",
  "game.session.write",
  "moderation.read",
  "audit.read",
  "ops.console.read",
  "release.read"
)
```

必须包含这些菜单 code：

```java
List.of("dashboard", "audit", "system", "users", "roles", "features", "quotas", "content", "worlds", "sessions", "moderation", "ops", "ops-console", "releases")
```

必须创建默认 admin：

- email：`seedProperties.defaultAdminEmail()`。
- password：`PasswordHasher.hash(seedProperties.defaultAdminPassword())`。
- role：`ADMIN`。
- status：`ACTIVE`。

- [ ] **Step 3：实现执行顺序**

`seed()` 顺序必须为：

1. permissions
2. role definitions
3. role permissions
4. feature flags
5. quota plans
6. users
7. auth providers
8. profiles
9. user role assignments
10. feature assignments
11. quota assignments
12. user quotas
13. admin menus

- [ ] **Step 4：写幂等测试**

```java
@Test
void seedCanRunTwiceWithoutDuplicateLogicalRecords() {
  seeder.seed();
  seeder.seed();

  verify(seedMapper, atLeast(2)).upsertPermission(any());
  verify(seedMapper, atLeast(2)).upsertAdminMenu(any());
}
```

- [ ] **Step 5：运行测试**

```bash
mvn -f apps/server-java/pom.xml -Dtest=CommercialFoundationSeederTest test
```

预期：全部通过。

- [ ] **Step 6：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/seed/domain apps/server-java/src/main/java/com/intavern/seed/service/CommercialFoundationSeeder.java apps/server-java/src/test/java/com/intavern/seed/service/CommercialFoundationSeederTest.java
git commit -m "feat(java): add commercial foundation seeder"
```

---

## Task 3：Ops 控制台样例数据 seed

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/seed/service/OpsConsoleSeeder.java`
- 新增测试：`apps/server-java/src/test/java/com/intavern/seed/service/OpsConsoleSeederTest.java`

**接口：**

- 消费：`SeedMapper`。
- 产出：`OpsConsoleSeeder.seed()`。

- [ ] **Step 1：迁移固定样例数据**

必须创建：

- DeploymentTarget：`name=local-stack`、`environment=LOCAL`、`baseUrl=http://localhost:3000`、`deployType=DOCKER_COMPOSE`。
- ReleaseVersion：`versionCode=v0.1.0-local`、`gitCommitSha=local-dev-bootstrap`、`title=Local bootstrap release`。
- PipelineRun：`pipelineName=local-bootstrap`、`triggerType=MANUAL`、`gitBranch=local`、`gitCommitSha=local-dev-bootstrap`、`status=SUCCEEDED`。
- DeploymentRecord：关联上面三条记录，`status=SUCCEEDED`。

- [ ] **Step 2：实现幂等规则**

- DeploymentTarget 使用 `(name, environment)` upsert。
- ReleaseVersion 使用 `versionCode` upsert。
- PipelineRun 没有唯一键，先按 `(pipelineName, gitCommitSha)` 查询，存在则复用，不存在才 insert。
- DeploymentRecord 先按 `(releaseVersionId, pipelineRunId, deploymentTargetId)` 查询，存在则跳过。

- [ ] **Step 3：运行测试**

```bash
mvn -f apps/server-java/pom.xml -Dtest=OpsConsoleSeederTest test
```

预期：全部通过。

- [ ] **Step 4：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/seed/service/OpsConsoleSeeder.java apps/server-java/src/test/java/com/intavern/seed/service/OpsConsoleSeederTest.java
git commit -m "feat(java): add ops console seeder"
```

---

## Task 4：seed runner 和脚本接入

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/seed/SeedCommandLineRunner.java`
- 修改：`config/local-stack.env.example`
- 修改：`scripts/render-stack-config.sh`
- 修改：`scripts/stack-deploy.sh`

**接口：**

- 消费：`CommercialFoundationSeeder`、`OpsConsoleSeeder`。
- 产出：Java runtime 一键部署时可执行 seed。

- [ ] **Step 1：实现 runner**

`SeedCommandLineRunner`：

- 只有 `intavern.seed.enabled=true` 时执行。
- `commercialFoundationEnabled=true` 时执行 commercial seed。
- `opsConsoleEnabled=true` 时执行 ops seed。
- 执行完成后打印 `Java seed completed.`。

- [ ] **Step 2：增加环境变量**

`config/local-stack.env.example`：

```dotenv
API_RUNTIME=nestjs
SEED_ENABLED=false
SEED_COMMERCIAL_FOUNDATION_ENABLED=true
SEED_OPS_CONSOLE_ENABLED=true
```

- [ ] **Step 3：修改渲染脚本**

`scripts/render-stack-config.sh` 给 `apps/server-java/.env` 写入：

```dotenv
SEED_ENABLED=$SEED_ENABLED
SEED_COMMERCIAL_FOUNDATION_ENABLED=$SEED_COMMERCIAL_FOUNDATION_ENABLED
SEED_OPS_CONSOLE_ENABLED=$SEED_OPS_CONSOLE_ENABLED
DEFAULT_ADMIN_EMAIL=$DEFAULT_ADMIN_EMAIL
DEFAULT_ADMIN_PASSWORD=$DEFAULT_ADMIN_PASSWORD
```

- [ ] **Step 4：修改部署脚本**

`scripts/stack-deploy.sh`：

- `API_RUNTIME=${API_RUNTIME:-nestjs}`。
- 当 `API_RUNTIME=nestjs` 时保留原 NestJS build/start/seed。
- 当 `API_RUNTIME=java` 时：
  - 执行 `mvn -f "$ROOT_DIR/apps/server-java/pom.xml" -DskipTests package`。
  - 执行一次 seed：`SEED_ENABLED=true java -jar "$ROOT_DIR/apps/server-java/target/interactive-narrative-tavern-server.jar" --spring.main.web-application-type=none`。
  - 启动 Java：`java -jar "$ROOT_DIR/apps/server-java/target/interactive-narrative-tavern-server.jar"`。
  - API 日志仍写 `$LOG_DIR/api.log`。

- [ ] **Step 5：运行脚本语法检查**

```bash
bash -n scripts/render-stack-config.sh
bash -n scripts/stack-deploy.sh
```

预期：无输出，退出码 0。

- [ ] **Step 6：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/seed/SeedCommandLineRunner.java config/local-stack.env.example scripts/render-stack-config.sh scripts/stack-deploy.sh
git commit -m "feat(java): wire seed into local stack runtime"
```

---

## Task 5：Session Cleanup 定时任务

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/tasks/SessionCleanupTask.java`
- 新增：`apps/server-java/src/main/java/com/intavern/tasks/persistence/TaskMapper.java`
- 新增：`apps/server-java/src/main/resources/mapper/tasks/TaskMapper.xml`
- 新增测试：`apps/server-java/src/test/java/com/intavern/tasks/SessionCleanupTaskTest.java`
- 修改：`apps/server-java/src/main/java/com/intavern/TavernServerApplication.java`
- 修改：`apps/server-java/src/main/resources/application.yml`

**接口：**

- 消费：`GameSession`。
- 产出：每小时自动清理 72 小时未更新 ACTIVE 会话。

- [ ] **Step 1：启用 scheduling**

启动类增加：

```java
@EnableScheduling
```

`application.yml` 增加：

```yaml
intavern:
  tasks:
    session-cleanup-enabled: ${SESSION_CLEANUP_ENABLED:true}
    stale-session-hours: ${STALE_SESSION_HOURS:72}
```

- [ ] **Step 2：实现 SQL**

```xml
<update id="markStaleSessionsAbandoned">
  UPDATE "GameSession"
  SET "status" = CAST('ABANDONED' AS "SessionStatus"),
      "updatedAt" = CURRENT_TIMESTAMP
  WHERE "status" = CAST('ACTIVE' AS "SessionStatus")
    AND "updatedAt" &lt; #{threshold}
</update>
```

- [ ] **Step 3：实现任务**

`SessionCleanupTask`：

- 使用 `@Scheduled(cron = "0 0 * * * *")`。
- 开关关闭时直接 return。
- threshold = now - staleSessionHours。
- mapper 返回 count 大于 0 时写日志。

- [ ] **Step 4：运行测试**

```bash
mvn -f apps/server-java/pom.xml -Dtest=SessionCleanupTaskTest test
```

预期：全部通过。

- [ ] **Step 5：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/tasks apps/server-java/src/main/resources/mapper/tasks apps/server-java/src/main/java/com/intavern/TavernServerApplication.java apps/server-java/src/main/resources/application.yml apps/server-java/src/test/java/com/intavern/tasks
git commit -m "feat(java): add session cleanup task"
```

---

## Task 6：Phase 6 集成验收

**文件：**

- 修改：无新增业务文件。

**接口：**

- 消费：Task 1-5 全部产物。
- 产出：Java runtime 可完成 seed、启动和任务清理。

- [ ] **Step 1：运行全量测试**

```bash
mvn -f apps/server-java/pom.xml test
bash -n scripts/render-stack-config.sh
bash -n scripts/stack-deploy.sh
```

预期：全部通过。

- [ ] **Step 2：Java seed 本地验证**

```bash
docker compose -f infra/docker-compose.yml up -d postgres redis minio create-bucket
bash scripts/db-migrate-java.sh config/local-stack.env
SEED_ENABLED=true SPRING_PROFILES_ACTIVE=local java -jar apps/server-java/target/interactive-narrative-tavern-server.jar --spring.main.web-application-type=none
```

预期：

- Permission、RoleDefinition、AdminMenu 有数据。
- 默认 admin 用户存在。
- Ops overview 有 local-stack 样例数据。

- [ ] **Step 3：Java runtime 一键部署验证**

```bash
API_RUNTIME=java bash scripts/stack-deploy.sh config/local-stack.env
```

预期：

- 不启动 NestJS `apps/api/dist/main.js`。
- `GET /api/health` 成功。
- 前端仍可打开。

- [ ] **Step 4：提交验收记录**

```bash
git status --short
git commit --allow-empty -m "test(java): verify seed jobs runtime phase"
```

---

## 自查结果

- 设计覆盖：本计划覆盖商业化 seed、Ops seed、Java seed runner、local stack runtime 接入和 session cleanup 定时任务。
- 幂等性：所有逻辑数据使用 upsert 或先查再插入，多次运行不重复。
- 运行时完整性：`API_RUNTIME=java` 不再依赖 NestJS build/start。
- 暂缓内容：完全删除 Prisma 和 NestJS 脚本放到最终切流计划。

---

## 执行交接

Plan complete and saved to `docs/superpowers/plans/2026-07-08-java-backend-phase6-seed-jobs-runtime.md`. Two execution options:

**1. Subagent-Driven（推荐）** - 每个 task 派发一个新 subagent，我在 task 之间 review。

**2. Inline Execution** - 在当前会话里使用 `superpowers:executing-plans` 执行，按 task 批量推进。

建议执行顺序：Phase 0 → Phase 1 → Phase 2 → Phase 3 → Phase 4 → Phase 5 → Phase 6。

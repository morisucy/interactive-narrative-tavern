# Java Backend Full Rebuild Cutover Implementation Plan

> **Superseded:** This plan was replaced on 2026-07-16 by [Java Backend Rebuild Master Plan](./2026-07-16-java-backend-rebuild-master-plan.md). Keep this file for historical context only; do not implement or claim tasks from it.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Rebuild the complete backend product surface in Java, remove NestJS from runtime scripts, Docker, CI, and docs, and make `apps/server-java` the active API implementation.

**Architecture:** Build a Spring Boot modular monolith under `apps/server-java`. PostgreSQL remains the database; Flyway owns schema migrations; MyBatis Plus owns persistence; Sa-Token owns auth and permission enforcement; the existing NestJS app is only a read-only behavior reference while Java reaches full parity.

**Tech Stack:** Java 21, Spring Boot 3.3.5, Maven, PostgreSQL 16, Flyway, MyBatis Plus, Sa-Token, Redis, MinIO, springdoc-openapi, Docker Compose, React/Vite, Bash smoke tests.

## Global Constraints

- This plan supersedes the older phased Java migration plans under `docs/superpowers/plans/2026-07-08-java-backend-phase*.md`.
- Java is the active backend runtime target; NestJS must be removed from default runtime, Docker, CI, and user-facing docs.
- `apps/api` may remain only as a read-only reference until its behavior is ported or intentionally discarded.
- Rebuild the full backend surface in Java: auth, users, game sessions, server-owned LLM, quota, world templates, uploads, audit, admin, ops-console, tasks, seed/runtime, local deployment, CI, and Docker.
- PostgreSQL remains the database.
- Flyway owns Java-side database migrations.
- The first Flyway migration must preserve the existing Prisma-managed PostgreSQL schema shape.
- MyBatis Plus is the Java persistence layer.
- Sa-Token is the Java auth and permission framework.
- Browser-side LLM orchestration must be removed from the target runtime; prompt assembly, provider credentials, routing, quota, logs, retries, and validation belong to the backend.
- The player web app remains at the repository root for this rebuild; `apps/web` is still the later destination.
- `apps/admin` remains an independent admin frontend.
- `/api/dev/bootstrap-user` is not part of the target architecture; it may exist only under local/dev/test profile while the frontend dependency is removed.
- No runtime command may require `npm run prisma:*` or `apps/api`.
- Do not delete business data.
- Do not execute `git reset --hard`.
- If `.kiro/` exists as an unrelated untracked directory, do not touch it.

---

## File Structure

### Java backend files to create or heavily expand

- `apps/server-java/pom.xml`: Java dependencies and build plugins.
- `apps/server-java/src/main/resources/application.yml`: typed runtime configuration, Flyway, MyBatis Plus, Sa-Token, Redis, MinIO, LLM, CORS.
- `apps/server-java/src/main/resources/db/migration/V1__init_schema.sql`: schema-equivalent copy of the existing Prisma init migration.
- `apps/server-java/src/main/resources/db/migration/V2__commercial_seed.sql`: default roles, permissions, features, quota plans, menus, admin/test/user accounts, ops demo data.
- `apps/server-java/src/main/resources/mapper/**/*.xml`: explicit MyBatis SQL for existing PostgreSQL table names.
- `apps/server-java/src/main/java/com/intavern/common/**`: API envelope, errors, trace, pagination, JSON helpers, current-user context.
- `apps/server-java/src/main/java/com/intavern/security/**`: Sa-Token setup, auth adapter, permission checks.
- `apps/server-java/src/main/java/com/intavern/auth/**`: register, login, refresh, logout, me, token/session behavior.
- `apps/server-java/src/main/java/com/intavern/user/**`: profile, saves, admin user listing and role updates.
- `apps/server-java/src/main/java/com/intavern/game/**`: session create/read/list/delete/finalize, turn append, generation endpoints, SSE.
- `apps/server-java/src/main/java/com/intavern/llm/**`: OpenAI-compatible client, streaming parser, circuit breaker, concurrency limiter, request log writer.
- `apps/server-java/src/main/java/com/intavern/quota/**`: quota lookup, reservation, token/turn accounting, rollback on generation failure.
- `apps/server-java/src/main/java/com/intavern/world/**`: world template CRUD/list/moderation behavior.
- `apps/server-java/src/main/java/com/intavern/upload/**`: MinIO upload and custom-world upload status.
- `apps/server-java/src/main/java/com/intavern/audit/**`: audit writer and admin query API.
- `apps/server-java/src/main/java/com/intavern/admin/**`: admin users and sessions API.
- `apps/server-java/src/main/java/com/intavern/ops/**`: ops-console overview, pipelines, releases, deployments.
- `apps/server-java/src/main/java/com/intavern/task/**`: cleanup scheduled jobs.
- `apps/server-java/src/test/java/com/intavern/**`: unit, controller, mapper, and smoke-support tests.

### Frontend and tooling files to modify

- `src/services/apiClient.ts`: unwrap Java `ApiResponse<T>` while rejecting business errors with traceId.
- `src/services/authClient.ts`: Java-compatible auth/refresh/logout client.
- `src/services/sessionPersistence.ts`: remove target dependency on `/api/dev/bootstrap-user`.
- `src/services/llmService.ts`: stop calling providers directly; call Java generation APIs.
- `src/services/streamClient.ts`: point SSE to Java generation stream.
- `apps/admin/src/services/api.ts`: align login body, token key, envelope handling, and admin endpoint responses.
- `config/local-stack.env.example`: default `API_RUNTIME=java` or remove runtime switch after scripts are converted.
- `scripts/render-stack-config.sh`: render only Java backend `.env`.
- `scripts/stack-deploy.sh`: build/package/run Java backend, run Flyway through Spring Boot startup, seed through Flyway or Java seed runner.
- `scripts/stack-status.sh`: report Java backend status and OpenAPI URL.
- `scripts/smoke-java-api.sh`: full player API smoke.
- `scripts/smoke-admin-api.sh`: full admin/ops API smoke.
- `Dockerfile.api`: replace with Java API image or rename to `Dockerfile.server-java`.
- `docker-compose.prod.yml`: build Java API image instead of NestJS.
- `.github/workflows/ci.yml`: remove API npm install/build/smoke; add Maven, Flyway-backed tests, Java API smoke, Docker Java image build.
- `package.json`: remove NestJS runtime scripts from default commands; add Java helpers.
- `README.md`: document Java backend as current runtime.
- `docs/api-local-setup.md`, `docs/local-docker-services.md`, `docs/ops-console-plan.md`: update runtime and migration ownership.

---

## Task 1: Java Dependency Baseline

**Files:**
- Modify: `apps/server-java/pom.xml`
- Modify: `apps/server-java/src/main/resources/application.yml`
- Modify: `apps/server-java/src/main/java/com/intavern/config/AppProperties.java`
- Test: `apps/server-java/src/test/java/com/intavern/TavernServerApplicationTests.java`

**Interfaces:**
- Consumes: existing Spring Boot Phase 0 app.
- Produces: Flyway, MyBatis Plus, Sa-Token, PostgreSQL, Redis, MinIO, and LLM configuration available to later tasks.

- [ ] **Step 1: Add failing dependency/config assertions**

Add assertions to `TavernServerApplicationTests` that the Spring context contains `DataSource`, `StringRedisTemplate`, `Flyway`, and `MinioClient` beans.

Run: `mvn -f apps/server-java/pom.xml test`

Expected: FAIL because Flyway and MyBatis/Sa-Token dependencies are not wired yet.

- [ ] **Step 2: Add Maven dependencies**

Add properties:

```xml
<flyway.version>10.20.1</flyway.version>
<mybatis-plus.version>3.5.9</mybatis-plus.version>
<sa-token.version>1.39.0</sa-token.version>
<bcprov.version>1.78.1</bcprov.version>
```

Add dependencies for `flyway-core`, `flyway-database-postgresql`, `mybatis-plus-spring-boot3-starter`, `sa-token-spring-boot3-starter`, and `bcprov-jdk18on`.

- [ ] **Step 3: Configure application.yml**

Ensure `application.yml` contains:

```yaml
spring:
  flyway:
    enabled: true
    locations: classpath:db/migration
    baseline-on-migrate: true
  datasource:
    url: ${SPRING_DATASOURCE_URL:jdbc:postgresql://127.0.0.1:5432/intavern}
    username: ${SPRING_DATASOURCE_USERNAME:intavern}
    password: ${SPRING_DATASOURCE_PASSWORD:intavern_local_dev}
    driver-class-name: org.postgresql.Driver

mybatis-plus:
  mapper-locations: classpath*:mapper/**/*.xml
  configuration:
    map-underscore-to-camel-case: false

sa-token:
  token-name: Authorization
  timeout: 86400
  is-concurrent: true
  is-share: false
  token-style: random-64
```

- [ ] **Step 4: Run baseline tests**

Run: `mvn -f apps/server-java/pom.xml test`

Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add apps/server-java/pom.xml apps/server-java/src/main/resources/application.yml apps/server-java/src/main/java/com/intavern/config/AppProperties.java apps/server-java/src/test/java/com/intavern/TavernServerApplicationTests.java
git commit -m "chore(java): wire backend platform dependencies"
```

---

## Task 2: Flyway Schema And Seed Ownership

**Files:**
- Create: `apps/server-java/src/main/resources/db/migration/V1__init_schema.sql`
- Create: `apps/server-java/src/main/resources/db/migration/V2__commercial_seed.sql`
- Create: `apps/server-java/src/test/java/com/intavern/db/FlywaySchemaTest.java`
- Modify: `scripts/stack-deploy.sh`
- Modify: `package.json`

**Interfaces:**
- Consumes: `prisma/migrations/0_init/migration.sql`.
- Produces: Java-owned database schema and seed path.

- [ ] **Step 1: Write schema smoke test**

Create `FlywaySchemaTest` that starts with an empty PostgreSQL-compatible test database and asserts the presence of tables: `"User"`, `"AuthSession"`, `"Permission"`, `"RoleDefinition"`, `"QuotaPlan"`, `"WorldTemplate"`, `"GameSession"`, `"GameTurn"`, `"LlmRequestLog"`, `"AssetObject"`, `"AuditLog"`, `"PipelineRun"`, `"ReleaseVersion"`, `"DeploymentRecord"`.

Run: `mvn -f apps/server-java/pom.xml -Dtest=FlywaySchemaTest test`

Expected: FAIL because migrations do not exist.

- [ ] **Step 2: Create Flyway V1**

Copy the SQL from `prisma/migrations/0_init/migration.sql` into `apps/server-java/src/main/resources/db/migration/V1__init_schema.sql`.

Keep quoted PostgreSQL identifiers exactly as generated by Prisma.

- [ ] **Step 3: Create Flyway V2 seed**

Create `V2__commercial_seed.sql` with idempotent `INSERT ... ON CONFLICT DO NOTHING` statements for:

```text
admin@example.com
tester@example.com
user@example.com
roles: ADMIN, TESTER, USER
features: admin.portal, gameplay.custom-world
quota plans: free, tester, admin
admin menus: dashboard, users, sessions, ops-console
ops records: one local target, one sample pipeline, one sample release, one sample deployment
```

Use password hashes compatible with the existing Java `PasswordHasher` implementation once Task 3 creates it. Before Task 3, use a fixed `passwordHash` value copied from the current seed reference in `apps/api/src/scripts/seed-commercial-foundation.ts`.

- [ ] **Step 4: Remove Prisma commands from deploy path**

In `scripts/stack-deploy.sh`, remove `npm run prisma:generate`, `npm run prisma:push`, `npm run seed:commercial`, and `npm run seed:ops-console` from the default path.

Spring Boot startup with Flyway is the schema/seed path.

- [ ] **Step 5: Run schema test**

Run: `mvn -f apps/server-java/pom.xml -Dtest=FlywaySchemaTest test`

Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add apps/server-java/src/main/resources/db/migration apps/server-java/src/test/java/com/intavern/db/FlywaySchemaTest.java scripts/stack-deploy.sh package.json
git commit -m "feat(java): move schema and seed ownership to Flyway"
```

---

## Task 3: Common API, Security, And Auth

**Files:**
- Create: `apps/server-java/src/main/java/com/intavern/security/**`
- Create: `apps/server-java/src/main/java/com/intavern/auth/**`
- Create: `apps/server-java/src/main/resources/mapper/auth/*.xml`
- Modify: `apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java`
- Test: `apps/server-java/src/test/java/com/intavern/auth/**`

**Interfaces:**
- Consumes: Flyway tables `"User"`, `"PlayerProfile"`, `"AuthSession"`, `"RoleDefinition"`, `"Permission"`, `"FeatureFlag"`, `"QuotaPlan"`, `"AdminMenu"`.
- Produces: `/api/auth/register`, `/api/auth/login`, `/api/auth/refresh`, `/api/auth/logout`, `/api/auth/me`, current-user context, Sa-Token permission bridge.

- [ ] **Step 1: Write auth controller tests**

Add tests for:

```text
POST /api/auth/login succeeds for tester@example.com / Tester123456!
GET /api/auth/me returns user, session, capabilities, roles, permissionCodes, featureFlags, menus
POST /api/auth/refresh rotates access token and refresh cookie
POST /api/auth/logout revokes the session
GET /api/auth/me after logout returns 401
```

Run: `mvn -f apps/server-java/pom.xml -Dtest=*Auth*Test test`

Expected: FAIL because auth controllers/services do not exist.

- [ ] **Step 2: Implement password and token services**

Create:

```text
PasswordHasher.matches(rawPassword, storedHash)
TokenService.newAccessToken()
TokenService.newRefreshToken()
TokenService.sha256Hex(rawToken)
```

Verify compatibility with existing `scrypt$<hex-salt>$<hex-digest>` and SHA-256 token hash behavior.

- [ ] **Step 3: Implement AuthMapper SQL**

Use explicit SQL with quoted identifiers for:

```sql
SELECT * FROM "User" WHERE "email" = #{email}
SELECT * FROM "AuthSession" WHERE "sessionTokenHash" = #{hash}
SELECT * FROM "AuthSession" WHERE "refreshTokenHash" = #{hash}
UPDATE "AuthSession" SET "status" = 'REVOKED' WHERE "id" = #{id}
```

Add capability queries for roles, permissions, features, quota, and menus.

- [ ] **Step 4: Implement auth endpoints**

Return the same frontend payload shape:

```json
{
  "accessToken": "...",
  "session": { "sessionId": "...", "expiresAt": "..." },
  "user": { "userId": "...", "email": "...", "nickname": "..." },
  "capabilities": {
    "roles": [],
    "permissionCodes": [],
    "featureFlags": {},
    "enabledFeatures": [],
    "currentQuota": null,
    "menus": []
  }
}
```

- [ ] **Step 5: Wire Sa-Token enforcement**

Sa-Token protects Java route access, while the capability payload remains stable for the frontend.

Admin-only APIs must require an admin role or permission.

- [ ] **Step 6: Run tests**

Run: `mvn -f apps/server-java/pom.xml -Dtest=*Auth*Test test`

Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add apps/server-java/src/main/java/com/intavern/security apps/server-java/src/main/java/com/intavern/auth apps/server-java/src/main/resources/mapper/auth apps/server-java/src/test/java/com/intavern/auth apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java
git commit -m "feat(java): rebuild auth and capability APIs"
```

---

## Task 4: Users, Admin Users, And Saves API

**Files:**
- Create: `apps/server-java/src/main/java/com/intavern/user/**`
- Create: `apps/server-java/src/main/java/com/intavern/admin/**`
- Create: `apps/server-java/src/main/resources/mapper/user/*.xml`
- Create: `apps/server-java/src/main/resources/mapper/admin/*.xml`
- Test: `apps/server-java/src/test/java/com/intavern/user/**`
- Test: `apps/server-java/src/test/java/com/intavern/admin/**`

**Interfaces:**
- Consumes: auth current-user context.
- Produces: `/api/users/me`, `/api/users/me/usage`, `/api/users/:userId/saves`, `/api/admin/users`, `/api/admin/sessions`, `/api/admin/users/:id/role`, `/api/admin/sessions/:id`.

- [ ] **Step 1: Write user/admin controller tests**

Cover:

```text
GET /api/users/me
PATCH /api/users/me
GET /api/users/:userId/saves rejects other users
GET /api/admin/users rejects non-admin
PATCH /api/admin/users/:id/role rejects invalid role
DELETE /api/admin/sessions/:id deletes an existing session
```

Expected: FAIL.

- [ ] **Step 2: Implement profile and usage APIs**

Read and update `"User"` and `"PlayerProfile"` with MyBatis Plus mapper XML.

- [ ] **Step 3: Implement saves API**

Return the same shape currently consumed by `src/services/sessionPersistence.ts`:

```json
{
  "items": [],
  "total": 0,
  "page": 1,
  "limit": 20
}
```

- [ ] **Step 4: Implement admin APIs**

Return paginated users and sessions with `items`, `total`, `page`, and `limit`.

Protect all admin routes using Sa-Token role/permission checks.

- [ ] **Step 5: Run tests**

Run: `mvn -f apps/server-java/pom.xml -Dtest=*User*Test,*Admin*Test test`

Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add apps/server-java/src/main/java/com/intavern/user apps/server-java/src/main/java/com/intavern/admin apps/server-java/src/main/resources/mapper/user apps/server-java/src/main/resources/mapper/admin apps/server-java/src/test/java/com/intavern/user apps/server-java/src/test/java/com/intavern/admin
git commit -m "feat(java): rebuild user and admin APIs"
```

---

## Task 5: Game Sessions And Turns

**Files:**
- Create: `apps/server-java/src/main/java/com/intavern/game/**`
- Create: `apps/server-java/src/main/resources/mapper/game/*.xml`
- Test: `apps/server-java/src/test/java/com/intavern/game/**`

**Interfaces:**
- Consumes: current-user context and world template lookup.
- Produces: `/api/sessions`, `/api/sessions/:sessionId`, `/api/sessions/:sessionId/turns`, `/api/sessions/:sessionId/finalize`, `/api/sessions/:sessionId`, `/api/sessions/:sessionId/generate-turn`, `/api/sessions/:sessionId/generate-turn-stream`.

- [ ] **Step 1: Write session persistence tests**

Port the behavior of `apps/api/test/session-persistence.smoke.mjs` into Java controller/integration tests:

```text
login tester
create session
list saves
load session
append turn
finalize session
delete session
```

Expected: FAIL.

- [ ] **Step 2: Implement session create/read/list/delete**

Write to `"Character"`, `"GameSession"`, `"GameTurn"`, and `"WorldTemplate"` exactly using current table names and JSONB columns.

- [ ] **Step 3: Implement turn append and finalize**

Increment round count only for `OPTION` and `FREE_TEXT`.

Persist pending options, pending event, attributes before/after, score changes, breakthrough flags, and raw LLM response JSON.

- [ ] **Step 4: Enforce ownership**

Every session read/write must verify `"GameSession"."userId"` equals the current user id.

- [ ] **Step 5: Run tests**

Run: `mvn -f apps/server-java/pom.xml -Dtest=*Game*Test test`

Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add apps/server-java/src/main/java/com/intavern/game apps/server-java/src/main/resources/mapper/game apps/server-java/src/test/java/com/intavern/game
git commit -m "feat(java): rebuild game session persistence"
```

---

## Task 6: Server-Owned LLM And Quota

**Files:**
- Create: `apps/server-java/src/main/java/com/intavern/llm/**`
- Create: `apps/server-java/src/main/java/com/intavern/quota/**`
- Create: `apps/server-java/src/main/resources/mapper/llm/*.xml`
- Create: `apps/server-java/src/main/resources/mapper/quota/*.xml`
- Modify: `src/services/llmService.ts`
- Modify: `src/services/streamClient.ts`
- Test: `apps/server-java/src/test/java/com/intavern/llm/**`
- Test: `apps/server-java/src/test/java/com/intavern/quota/**`

**Interfaces:**
- Consumes: game session context and quota tables.
- Produces: server-side story generation, SSE stream generation, LLM request logs, quota reservation/deduction.

- [ ] **Step 1: Write LLM service tests with fake provider**

Use a fake OpenAI-compatible provider in tests to verify:

```text
chat completion sends server-built messages
SSE chunks are forwarded
empty response becomes PARSE_ERROR
timeout becomes TIMEOUT
quota is reserved before generation
quota is released or marked failed when generation fails
LlmRequestLog row is written
```

Expected: FAIL.

- [ ] **Step 2: Implement Java LLM client**

Support:

```text
LLM_BASE_URL
LLM_MODEL
LLM_API_KEY
OLLAMA_BASE_URL
LLM_MAX_CONCURRENCY
thinkEnabled
stream=false and stream=true
```

- [ ] **Step 3: Implement quota service**

Use database updates inside transactions for daily turn/token usage.

Reject requests over quota before calling the provider.

- [ ] **Step 4: Move frontend calls to Java APIs**

Update `src/services/llmService.ts` so public functions call:

```text
POST /api/sessions/:sessionId/generate-turn
POST /api/sessions/:sessionId/generate-turn-stream
POST /api/world-templates/parse-custom-world
POST /api/world-templates/generate-talents
```

Remove direct provider `Authorization` header construction from the browser.

- [ ] **Step 5: Run Java and frontend checks**

Run:

```bash
mvn -f apps/server-java/pom.xml -Dtest=*Llm*Test,*Quota*Test test
npm run build
```

Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add apps/server-java/src/main/java/com/intavern/llm apps/server-java/src/main/java/com/intavern/quota apps/server-java/src/main/resources/mapper/llm apps/server-java/src/main/resources/mapper/quota apps/server-java/src/test/java/com/intavern/llm apps/server-java/src/test/java/com/intavern/quota src/services/llmService.ts src/services/streamClient.ts
git commit -m "feat(java): own LLM generation and quota enforcement"
```

---

## Task 7: World Templates, Uploads, Audit, Ops

**Files:**
- Create: `apps/server-java/src/main/java/com/intavern/world/**`
- Create: `apps/server-java/src/main/java/com/intavern/upload/**`
- Create: `apps/server-java/src/main/java/com/intavern/audit/**`
- Create: `apps/server-java/src/main/java/com/intavern/ops/**`
- Create: `apps/server-java/src/main/resources/mapper/world/*.xml`
- Create: `apps/server-java/src/main/resources/mapper/upload/*.xml`
- Create: `apps/server-java/src/main/resources/mapper/audit/*.xml`
- Create: `apps/server-java/src/main/resources/mapper/ops/*.xml`
- Test: `apps/server-java/src/test/java/com/intavern/world/**`
- Test: `apps/server-java/src/test/java/com/intavern/upload/**`
- Test: `apps/server-java/src/test/java/com/intavern/audit/**`
- Test: `apps/server-java/src/test/java/com/intavern/ops/**`

**Interfaces:**
- Consumes: auth, quota, MinIO config, audit writer.
- Produces: `/api/world-templates/*`, `/api/uploads/*`, `/api/audit-logs`, `/api/ops-console/*`.

- [ ] **Step 1: Write API tests**

Cover:

```text
GET /api/world-templates
POST /api/world-templates as admin
PATCH /api/world-templates/:id as admin
POST /api/uploads/custom-world
GET /api/uploads/:id
GET /api/audit-logs as admin
GET /api/ops-console/overview as admin
GET /api/ops-console/pipelines as admin
GET /api/ops-console/releases as admin
GET /api/ops-console/deployments as admin
```

Expected: FAIL.

- [ ] **Step 2: Implement world templates**

Use existing `"WorldTemplate"` columns and visibility/moderation enums.

- [ ] **Step 3: Implement uploads**

Store object bytes in MinIO and metadata in `"CustomWorldUpload"` and `"AssetObject"`.

- [ ] **Step 4: Implement audit**

Write audit records on auth, admin, session delete, world template mutation, upload mutation, and ops actions.

- [ ] **Step 5: Implement ops-console**

Read `"PipelineRun"`, `"ReleaseVersion"`, `"DeploymentRecord"`, and `"DeploymentTarget"` using existing response shape.

- [ ] **Step 6: Run tests**

Run: `mvn -f apps/server-java/pom.xml -Dtest=*World*Test,*Upload*Test,*Audit*Test,*Ops*Test test`

Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add apps/server-java/src/main/java/com/intavern/world apps/server-java/src/main/java/com/intavern/upload apps/server-java/src/main/java/com/intavern/audit apps/server-java/src/main/java/com/intavern/ops apps/server-java/src/main/resources/mapper/world apps/server-java/src/main/resources/mapper/upload apps/server-java/src/main/resources/mapper/audit apps/server-java/src/main/resources/mapper/ops apps/server-java/src/test/java/com/intavern/world apps/server-java/src/test/java/com/intavern/upload apps/server-java/src/test/java/com/intavern/audit apps/server-java/src/test/java/com/intavern/ops
git commit -m "feat(java): rebuild content admin and ops APIs"
```

---

## Task 8: Frontend And Admin Contract Alignment

**Files:**
- Modify: `src/services/apiClient.ts`
- Modify: `src/services/authClient.ts`
- Modify: `src/services/sessionPersistence.ts`
- Modify: `src/store/useGameStore.ts`
- Modify: `apps/admin/src/services/api.ts`
- Modify: `apps/admin/src/components/LoginGate.tsx`
- Test: add or update frontend service tests if test tooling exists; otherwise validate through builds and smoke scripts.

**Interfaces:**
- Consumes: Java envelope responses and Java auth endpoints.
- Produces: player and admin frontends that no longer depend on NestJS response quirks or dev bootstrap identity.

- [ ] **Step 1: Update player API client**

Make `apiRequest<T>` accept both:

```json
{ "code": "SUCCESS", "data": {} }
```

and legacy direct JSON during transition, but all new Java success paths should unwrap `data`.

On non-success Java envelope, throw `ApiError` with `code`, `message`, `status`, `details`, and `traceId`.

- [ ] **Step 2: Remove target bootstrap dependency**

Replace target app startup reliance on `/api/dev/bootstrap-user` with real login state.

Keep the function only for local profile manual debugging if still referenced by tests.

- [ ] **Step 3: Align admin login**

Change admin login request body from:

```json
{ "username": "...", "password": "..." }
```

to:

```json
{ "email": "...", "password": "..." }
```

Use the same token storage key as the player client: `intavern.accessToken`.

- [ ] **Step 4: Run frontend builds**

Run:

```bash
npm run build
npm run build:admin
```

Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add src/services/apiClient.ts src/services/authClient.ts src/services/sessionPersistence.ts src/store/useGameStore.ts apps/admin/src/services/api.ts apps/admin/src/components/LoginGate.tsx
git commit -m "feat(frontend): align clients with Java API contracts"
```

---

## Task 9: Runtime, Docker, CI, And Docs Cutover

**Files:**
- Modify: `config/local-stack.env.example`
- Modify: `scripts/render-stack-config.sh`
- Modify: `scripts/stack-deploy.sh`
- Modify: `scripts/stack-status.sh`
- Create: `scripts/smoke-java-api.sh`
- Create: `scripts/smoke-admin-api.sh`
- Modify: `Dockerfile.api` or create `Dockerfile.server-java`
- Modify: `docker-compose.prod.yml`
- Modify: `.github/workflows/ci.yml`
- Modify: `package.json`
- Modify: `README.md`
- Modify: `docs/api-local-setup.md`
- Modify: `docs/local-docker-services.md`

**Interfaces:**
- Consumes: Java backend complete product surface.
- Produces: NestJS-free runtime surface.

- [ ] **Step 1: Write smoke scripts**

`scripts/smoke-java-api.sh` must verify:

```text
GET /api/health
POST /api/auth/login
GET /api/auth/me
GET /api/world-templates
POST /api/sessions
POST /api/sessions/:id/turns
GET /api/users/:userId/saves
GET /api/sessions/:id
POST /api/sessions/:id/finalize
POST /api/auth/logout
```

`scripts/smoke-admin-api.sh` must verify:

```text
POST /api/auth/login as admin
GET /api/admin/users
GET /api/admin/sessions
GET /api/audit-logs
GET /api/ops-console/overview
GET /api/ops-console/pipelines
GET /api/ops-console/releases
GET /api/ops-console/deployments
```

- [ ] **Step 2: Convert local stack scripts**

`scripts/stack-deploy.sh` must:

```text
render Java env
start postgres redis minio pgAdmin
build apps/server-java
start Java jar
start root Vite player app
start apps/admin Vite app
wait for /api/health
run smoke scripts when STACK_RUN_SMOKE=true
```

It must not install or build `apps/api`.

- [ ] **Step 3: Convert Docker production stack**

Build the API service from Java.

Remove Node API build stages from the active API image.

- [ ] **Step 4: Convert CI**

CI must run:

```bash
mvn -f apps/server-java/pom.xml test
npm ci
npm run build
npm ci --prefix apps/admin
npm run build --prefix apps/admin
bash -n scripts/render-stack-config.sh
bash -n scripts/stack-deploy.sh
```

It must not run `npm ci --prefix apps/api`, `npm run build --prefix apps/api`, or Prisma push/generate in the active path.

- [ ] **Step 5: Update docs**

README and local setup docs must say Java is the current backend runtime.

Mention `apps/api` only as legacy reference material.

- [ ] **Step 6: Run checks**

Run:

```bash
bash -n scripts/render-stack-config.sh
bash -n scripts/stack-deploy.sh
bash -n scripts/stack-status.sh
bash -n scripts/smoke-java-api.sh
bash -n scripts/smoke-admin-api.sh
mvn -f apps/server-java/pom.xml test
npm run build
npm run build:admin
```

Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add config/local-stack.env.example scripts Dockerfile.api docker-compose.prod.yml .github/workflows/ci.yml package.json README.md docs/api-local-setup.md docs/local-docker-services.md
git commit -m "chore: cut runtime surface over to Java"
```

---

## Task 10: Final Verification And NestJS Reference Freeze

**Files:**
- Create: `docs/migration/nestjs-reference-freeze.md`
- Modify: `README.md`
- Optional move after confirmation: `apps/api` to `legacy/apps-api-nestjs-reference`

**Interfaces:**
- Consumes: all prior Java runtime tasks.
- Produces: final documented state and no active NestJS runtime.

- [ ] **Step 1: Write freeze note**

Create `docs/migration/nestjs-reference-freeze.md` documenting:

```text
apps/api is not an active runtime
no new product work goes into apps/api
behavior may be copied into Java only through tests
Prisma is not a migration tool for this project anymore
PostgreSQL + Flyway is the schema path
```

- [ ] **Step 2: Confirm no runtime references**

Run:

```bash
rg -n "apps/api|prisma:generate|prisma:push|seed:commercial|seed:ops-console|API_RUNTIME=nestjs|Dockerfile.api" README.md docs scripts .github package.json docker-compose.prod.yml
```

Expected: only legacy-reference notes remain.

- [ ] **Step 3: Run full local verification**

Run:

```bash
mvn -f apps/server-java/pom.xml test
npm run build
npm run build:admin
STACK_RUN_SMOKE=true bash scripts/stack-deploy.sh config/local-stack.env
bash scripts/smoke-java-api.sh
bash scripts/smoke-admin-api.sh
```

Expected: PASS.

- [ ] **Step 4: Commit**

```bash
git add docs/migration/nestjs-reference-freeze.md README.md
git commit -m "docs: freeze NestJS backend as reference only"
```

---

## Self-Review

**Spec coverage:** This plan covers immediate Java cutover, full backend rebuild, NestJS removal from runtime, PostgreSQL retention, Flyway migration ownership, MyBatis Plus persistence, Sa-Token auth, server-owned LLM, independent admin app, root player app preservation, local deployment, Docker, CI, smoke, and docs.

**Placeholder scan:** No placeholder markers were found. Each task has files, interfaces, concrete endpoints, commands, and expected outcomes.

**Type consistency:** The same API paths and table names are used throughout: `/api/auth/*`, `/api/users/*`, `/api/sessions/*`, `/api/world-templates/*`, `/api/uploads/*`, `/api/audit-logs`, `/api/admin/*`, `/api/ops-console/*`; PostgreSQL quoted table names follow the current Prisma schema.

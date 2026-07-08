# Java 后台 Phase 7 最终切流与 NestJS 清理实施计划

> **给 agentic worker 的要求：** 实施本计划时必须使用 `superpowers:subagent-driven-development`（推荐）或 `superpowers:executing-plans`。所有步骤使用 checkbox（`- [ ]`）追踪。

**目标：** 完成 Java 后台最终切流，建立接口契约回归，移除 NestJS 运行依赖，更新部署和维护文档，让项目后台正式收敛到 Java Spring Boot。

**架构：** 本阶段先用契约测试和端到端冒烟验证证明 Java 接口覆盖 NestJS 对外行为，再将 `API_RUNTIME` 默认值切换为 `java`。NestJS 代码在一个独立清理提交中移出运行链路，保留必要的迁移参考文档，不再作为本地部署和生产形态的一部分。

**技术栈：** Java 21、Spring Boot 3、Maven、React/Vite、Docker Compose、Bash、OpenAPI、curl smoke tests。

## 全局约束

- 本计划必须在 Phase 0 到 Phase 6 已完成后执行。
- Phase 0.5 必须已完成，Java/Flyway 必须是当前唯一数据库迁移入口。
- 执行最终切流前，`scripts/db-migrate-java.sh` 必须在空库和已有开发库两种场景验证通过。
- 删除或停止维护 NestJS 运行链路前，必须完成 Java contract smoke。
- `API_RUNTIME` 默认值从 `nestjs` 改为 `java`。
- `stack-deploy.sh` 默认启动 Java 后台。
- 前端和 admin 前端不得再依赖 NestJS 直出响应作为唯一契约。
- Prisma schema 在最终清理前只作为历史 schema 参考；不得再作为本地或部署迁移工具。
- Prisma push 命令不得出现在 Java runtime、smoke、cutover 或默认部署命令中。
- 不删除业务数据。
- 不执行 `git reset --hard`。
- 如果 `.kiro/` 作为无关未跟踪目录存在，不要触碰它。

---

## 文件结构

新增文件：

- `scripts/smoke-java-api.sh`：Java API 契约冒烟脚本。
- `scripts/smoke-admin-api.sh`：admin 和 ops 契约冒烟脚本。
- `docs/migration/java-backend-cutover-checklist.md`：切流检查清单。
- `docs/migration/nestjs-retirement-notes.md`：NestJS 退役说明。
- `docs/runbooks/local-java-stack.md`：Java 本地部署运维手册。

修改文件：

- `config/local-stack.env.example`：`API_RUNTIME=java`。
- `scripts/stack-deploy.sh`：默认 Java，NestJS 分支标记 legacy。
- `scripts/stack-status.sh`：展示 Java pid、Java health、OpenAPI URL。
- `package.json`：脚本收敛到 Java 后台命令。
- `README.md` 或项目现有入口文档：改为 Java 后台说明。
- `docs/superpowers/specs/2026-07-07-java-backend-migration-design.md`：补充切流结果。

可能删除或移动：

- `apps/api`：在 Java/Flyway 迁移、Java seed、contract smoke 全部通过后，移到 `legacy/apps-api-nestjs` 或删除。
- `apps/api/package.json`：随 NestJS 目录一起处理。
- NestJS-only npm scripts：`dev:api`、`build:api`、`prisma:*` 中不再适用于 Java runtime 的脚本。

---

## Task 1：Java API 契约冒烟脚本

**文件：**

- 新增：`scripts/smoke-java-api.sh`
- 新增：`scripts/smoke-admin-api.sh`

**接口：**

- 消费：Phase 0-6 的 Java API。
- 产出：切流前可重复执行的 smoke 验证。

- [ ] **Step 1：编写核心 API smoke**

`scripts/smoke-java-api.sh` 必须验证：

```bash
GET /api/health
POST /api/auth/register
POST /api/auth/login
GET /api/auth/me
POST /api/sessions
POST /api/sessions/:sessionId/turns
GET /api/users/:userId/saves
GET /api/sessions/:sessionId
POST /api/sessions/:sessionId/finalize
GET /api/world-templates
POST /api/uploads/custom-world
POST /api/auth/logout
```

脚本规则：

- 使用 `set -euo pipefail`。
- 默认 `API_BASE_URL=${API_BASE_URL:-http://127.0.0.1:3000}`。
- 失败时打印失败 endpoint。
- 成功时打印 `Java API smoke passed.`。

- [ ] **Step 2：编写 admin API smoke**

`scripts/smoke-admin-api.sh` 必须验证：

```bash
POST /api/auth/login
GET /api/admin/users
GET /api/admin/sessions
GET /api/audit-logs
GET /api/ops-console/overview
GET /api/ops-console/pipelines
GET /api/ops-console/releases
GET /api/ops-console/deployments
```

脚本从环境变量读取：

```bash
ADMIN_EMAIL=${ADMIN_EMAIL:-admin@example.com}
ADMIN_PASSWORD=${ADMIN_PASSWORD:-admin123456}
```

- [ ] **Step 3：运行脚本语法检查**

```bash
bash -n scripts/smoke-java-api.sh
bash -n scripts/smoke-admin-api.sh
```

预期：无输出，退出码 0。

- [ ] **Step 4：提交**

```bash
git add scripts/smoke-java-api.sh scripts/smoke-admin-api.sh
git commit -m "test(java): add API smoke checks"
```

---

## Task 2：全量 Java 回归矩阵

**文件：**

- 新增：`docs/migration/java-backend-cutover-checklist.md`

**接口：**

- 消费：所有 Phase 的验证命令。
- 产出：切流前检查清单。

- [ ] **Step 1：写检查清单**

清单必须包含：

```markdown
# Java 后台切流检查清单

## 必跑命令

- [ ] `mvn -f apps/server-java/pom.xml test`
- [ ] `npm run typecheck`
- [ ] `npm run build`
- [ ] `npm run build:admin`
- [ ] `bash -n scripts/render-stack-config.sh`
- [ ] `bash -n scripts/stack-deploy.sh`
- [ ] `API_RUNTIME=java bash scripts/stack-deploy.sh config/local-stack.env`
- [ ] `bash scripts/smoke-java-api.sh`
- [ ] `bash scripts/smoke-admin-api.sh`

## 必验接口

- [ ] 认证
- [ ] 用户资料
- [ ] 会话存档
- [ ] LLM 同步生成
- [ ] LLM SSE 生成
- [ ] 世界模板
- [ ] 上传
- [ ] 审计
- [ ] admin
- [ ] ops-console
- [ ] session cleanup

## 回滚策略

- [ ] 修改 `API_RUNTIME=nestjs`
- [ ] 重新执行 `bash scripts/stack-deploy.sh config/local-stack.env`
- [ ] 验证 `GET /api/health`
```

- [ ] **Step 2：提交**

```bash
git add docs/migration/java-backend-cutover-checklist.md
git commit -m "docs: add Java cutover checklist"
```

---

## Task 3：默认 runtime 切到 Java

**文件：**

- 修改：`config/local-stack.env.example`
- 修改：`scripts/stack-deploy.sh`
- 修改：`scripts/stack-status.sh`
- 修改：`package.json`

**接口：**

- 消费：Phase 6 runtime 支持。
- 产出：默认一键部署启动 Java 后台。

- [ ] **Step 1：修改默认 runtime**

`config/local-stack.env.example`：

```dotenv
API_RUNTIME=java
```

`scripts/stack-deploy.sh`：

```bash
API_RUNTIME="${API_RUNTIME:-java}"
```

- [ ] **Step 2：收敛 package scripts**

`package.json` scripts 改为：

```json
{
  "dev:api": "mvn -f apps/server-java/pom.xml spring-boot:run",
  "build:api": "mvn -f apps/server-java/pom.xml -DskipTests package",
  "test:api": "mvn -f apps/server-java/pom.xml test",
  "seed:commercial": "SEED_ENABLED=true mvn -f apps/server-java/pom.xml spring-boot:run -Dspring-boot.run.arguments=--spring.main.web-application-type=none"
}
```

保留 NestJS legacy 脚本时命名必须带 `legacy`：

```json
{
  "legacy:dev:nestjs": "npm run start:dev --prefix apps/api",
  "legacy:build:nestjs": "npm run build --prefix apps/api"
}
```

- [ ] **Step 3：增强 status**

`scripts/stack-status.sh` 输出必须包含：

```text
API runtime: java
Java health: <status>
OpenAPI: http://127.0.0.1:3000/swagger-ui/index.html
```

- [ ] **Step 4：运行验证**

```bash
node -e "JSON.parse(require('fs').readFileSync('package.json','utf8'))"
bash -n scripts/stack-deploy.sh
bash -n scripts/stack-status.sh
```

预期：全部通过。

- [ ] **Step 5：提交**

```bash
git add config/local-stack.env.example scripts/stack-deploy.sh scripts/stack-status.sh package.json
git commit -m "chore: switch default API runtime to Java"
```

---

## Task 4：文档收尾

**文件：**

- 新增：`docs/runbooks/local-java-stack.md`
- 新增：`docs/migration/nestjs-retirement-notes.md`
- 修改：`README.md`
- 修改：`docs/superpowers/specs/2026-07-07-java-backend-migration-design.md`

**接口：**

- 消费：Phase 0-7 实际成果。
- 产出：维护者能按 Java 后台运行和排障。

- [ ] **Step 1：写 Java 本地运行手册**

`docs/runbooks/local-java-stack.md` 必须包含：

```markdown
# Java 本地栈运行手册

## 启动

1. 复制 `config/local-stack.env.example` 为 `config/local-stack.env`
2. 确认 `API_RUNTIME=java`
3. 执行 `bash scripts/stack-deploy.sh config/local-stack.env`

## 常用地址

- Web: `http://127.0.0.1:5173`
- Admin: `http://127.0.0.1:5174`
- API: `http://127.0.0.1:3000`
- OpenAPI: `http://127.0.0.1:3000/swagger-ui/index.html`
- MinIO: `http://127.0.0.1:9001`
- pgAdmin: `http://127.0.0.1:5050`

## 验证

- `bash scripts/smoke-java-api.sh`
- `bash scripts/smoke-admin-api.sh`
```

- [ ] **Step 2：写 NestJS 退役说明**

`docs/migration/nestjs-retirement-notes.md` 必须说明：

- Java 后台是默认 runtime。
- NestJS 目录仅作为历史参考或 legacy fallback。
- 新接口必须写到 `apps/server-java`。
- 数据库契约仍以当前 PostgreSQL schema 为准。
- 删除 NestJS 前需要保留最近一个可回滚 tag。

- [ ] **Step 3：更新 README**

README 的后台说明改为 Java：

```markdown
Backend: Java 21 + Spring Boot 3
Run: `bash scripts/stack-deploy.sh config/local-stack.env`
API docs: `http://127.0.0.1:3000/swagger-ui/index.html`
```

- [ ] **Step 4：提交**

```bash
git add docs/runbooks/local-java-stack.md docs/migration/nestjs-retirement-notes.md README.md docs/superpowers/specs/2026-07-07-java-backend-migration-design.md
git commit -m "docs: finalize Java backend runbooks"
```

---

## Task 5：NestJS 运行链路清理

**文件：**

- 移动或删除：`apps/api`
- 修改：`package.json`
- 修改：`scripts/stack-deploy.sh`
- 修改：`scripts/render-stack-config.sh`
- 修改：`infra/docker-compose.yml` 如存在 NestJS API service。

**接口：**

- 消费：Task 1-4 全部验证。
- 产出：项目不再依赖 NestJS 运行。

- [ ] **Step 1：确认切流清单已完成**

执行：

```bash
mvn -f apps/server-java/pom.xml test
npm run build
npm run build:admin
API_RUNTIME=java bash scripts/stack-deploy.sh config/local-stack.env
bash scripts/smoke-java-api.sh
bash scripts/smoke-admin-api.sh
```

预期：全部通过。

- [ ] **Step 2：选择清理方式**

默认选择“移动到 legacy”：

```bash
mkdir -p legacy
git mv apps/api legacy/apps-api-nestjs
```

执行本步骤前必须确认：

- `bash scripts/db-migrate-java.sh config/local-stack.env` 已通过。
- Phase 0.5 的 Phase 1-7 文档红线扫描无输出。
- `scripts/stack-deploy.sh` 的 Java runtime 分支不再调用 Prisma。
- Java seed 已按 `docs/migration/java-seed-data-map.md` 验收。

如果团队确认不再需要历史源码，可以在单独提交中删除 legacy 目录。

- [ ] **Step 3：移除 NestJS runtime 引用**

清理：

- `package.json` 中 NestJS build/start 脚本。
- `scripts/render-stack-config.sh` 中 `apps/api/.env` 渲染。
- `scripts/stack-deploy.sh` 中 NestJS build/start 分支。

保留说明：

- `legacy/apps-api-nestjs` 不参与默认 build。
- `README.md` 指向 Java runbook。

- [ ] **Step 4：运行检查**

```bash
rg -n "apps/api|NestJS|nestjs|legacy:dev:nestjs|legacy:build:nestjs" package.json scripts README.md docs apps/server-java
node -e "JSON.parse(require('fs').readFileSync('package.json','utf8'))"
bash -n scripts/stack-deploy.sh
```

预期：

- 只允许 docs/legacy 说明中出现 NestJS。
- package JSON 有效。
- shell 语法检查通过。

- [ ] **Step 5：提交**

```bash
git add package.json scripts README.md docs legacy
git commit -m "chore: retire NestJS runtime"
```

---

## Task 6：最终验收和标记

**文件：**

- 修改：无新增业务文件。

**接口：**

- 消费：Task 1-5 全部产物。
- 产出：Java 后台迁移完成的最终验证记录。

- [ ] **Step 1：最终命令验证**

```bash
mvn -f apps/server-java/pom.xml test
npm run typecheck
npm run build
npm run build:admin
API_RUNTIME=java bash scripts/stack-deploy.sh config/local-stack.env
bash scripts/smoke-java-api.sh
bash scripts/smoke-admin-api.sh
```

预期：全部通过。

- [ ] **Step 2：记录最终状态**

```bash
git status --short
git log --oneline -10
```

预期：除了用户明确保留的未跟踪文件外，没有迁移相关未提交改动。

- [ ] **Step 3：创建迁移完成提交**

```bash
git commit --allow-empty -m "chore: complete Java backend migration"
```

- [ ] **Step 4：建议创建 tag**

```bash
git tag java-backend-cutover-2026-07-08
```

---

## 自查结果

- 设计覆盖：本计划覆盖契约 smoke、默认 runtime 切换、文档收尾、NestJS 运行链路清理和最终验收。
- 回滚策略：保留切流清单中的 `API_RUNTIME=nestjs` 回滚路径，直到 NestJS runtime 清理提交执行前。
- 风险控制：NestJS 清理前必须完成 Java smoke 和构建验证。
- 维护性：切流后新后台工作只进入 `apps/server-java`。

---

## 执行交接

Plan complete and saved to `docs/superpowers/plans/2026-07-08-java-backend-phase7-cutover-cleanup.md`. Two execution options:

**1. Subagent-Driven（推荐）** - 每个 task 派发一个新 subagent，我在 task 之间 review。

**2. Inline Execution** - 在当前会话里使用 `superpowers:executing-plans` 执行，按 task 批量推进。

建议执行顺序：Phase 0 → Phase 1 → Phase 2 → Phase 3 → Phase 4 → Phase 5 → Phase 6 → Phase 7。

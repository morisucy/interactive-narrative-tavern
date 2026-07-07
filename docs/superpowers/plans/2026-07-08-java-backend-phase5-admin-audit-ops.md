# Java 后台 Phase 5 审计、管理后台与运维控制台迁移实施计划

> **给 agentic worker 的要求：** 实施本计划时必须使用 `superpowers:subagent-driven-development`（推荐）或 `superpowers:executing-plans`。所有步骤使用 checkbox（`- [ ]`）追踪。

**目标：** 迁移审计日志查询、管理后台用户/会话管理、Ops 控制台概览/流水线/发布/部署接口，并修复 admin 前端对 Java `ApiResponse<T>` envelope 的兼容问题。

**架构：** 后台接口统一使用 Phase 1 的认证上下文，admin 权限由 `CurrentUser.isAdmin()` 和 ADMIN 角色兜底判断。审计日志使用独立 `AuditService`，业务模块可调用 `auditService.log(...)` 写入；Ops 控制台保留当前“本地可落地占位控制台”语义，读取 pipeline/release/deployment 表，不引入外部 Jenkins 依赖。

**技术栈：** Java 21、Spring Boot 3、MyBatis Plus、PostgreSQL、React/Vite admin、TypeScript。

## 全局约束

- 本计划必须在 Phase 0、Phase 1、Phase 2 已完成后执行。
- 不删除 `apps/api`；NestJS 继续作为行为参考。
- `/api/audit-logs` 必须 admin-only。
- `/api/admin/*` 必须 admin-only。
- `/api/ops-console/*` 必须 admin-only；这是对当前 NestJS 未加权限的补强。
- `PATCH /api/admin/users/:id/role` 只允许 `USER` 或 `ADMIN`。
- 最后一个 ADMIN 不能被降级为 USER。
- `DELETE /api/admin/sessions/:id` 必须物理删除 GameSession，并依赖 GameTurn cascade。
- 审计分页默认 page=1、limit=50。
- 管理后台分页默认 page=1、limit=20，limit 最大 100。
- Ops 列表默认取最新 20 条。
- admin 前端必须同时兼容 NestJS 直出响应和 Java envelope。
- 如果 `.kiro/` 作为无关未跟踪目录存在，不要触碰它。

---

## 文件结构

新增 Java 文件：

- `apps/server-java/src/main/java/com/intavern/common/security/AdminOnly.java`：admin-only 标记。
- `apps/server-java/src/main/java/com/intavern/common/security/AdminOnlyInterceptor.java`：admin 权限拦截。
- `apps/server-java/src/main/java/com/intavern/audit/api/AuditController.java`：审计查询接口。
- `apps/server-java/src/main/java/com/intavern/audit/api/dto/AuditQueryRequest.java`：审计查询参数。
- `apps/server-java/src/main/java/com/intavern/audit/api/vo/AuditLogPayload.java`：审计日志响应。
- `apps/server-java/src/main/java/com/intavern/audit/api/vo/AuditQueryResponse.java`：审计分页响应。
- `apps/server-java/src/main/java/com/intavern/audit/domain/AuditLogCommand.java`：审计写入命令。
- `apps/server-java/src/main/java/com/intavern/audit/persistence/AuditLogMapper.java`：审计 mapper。
- `apps/server-java/src/main/java/com/intavern/audit/persistence/record/AuditLogRecord.java`：审计记录。
- `apps/server-java/src/main/java/com/intavern/audit/service/AuditService.java`：审计服务。
- `apps/server-java/src/main/resources/mapper/audit/AuditLogMapper.xml`：审计 SQL。
- `apps/server-java/src/main/java/com/intavern/admin/api/AdminController.java`：管理后台接口。
- `apps/server-java/src/main/java/com/intavern/admin/api/dto/UpdateUserRoleRequest.java`：角色修改请求。
- `apps/server-java/src/main/java/com/intavern/admin/api/vo/AdminUserPayload.java`：用户响应。
- `apps/server-java/src/main/java/com/intavern/admin/api/vo/AdminSessionPayload.java`：会话响应。
- `apps/server-java/src/main/java/com/intavern/admin/api/vo/AdminPageResponse.java`：后台分页响应。
- `apps/server-java/src/main/java/com/intavern/admin/persistence/AdminMapper.java`：后台 mapper。
- `apps/server-java/src/main/java/com/intavern/admin/service/AdminService.java`：后台服务。
- `apps/server-java/src/main/resources/mapper/admin/AdminMapper.xml`：后台 SQL。
- `apps/server-java/src/main/java/com/intavern/ops/api/OpsConsoleController.java`：Ops 控制台接口。
- `apps/server-java/src/main/java/com/intavern/ops/api/vo/OpsOverviewResponse.java`：概览响应。
- `apps/server-java/src/main/java/com/intavern/ops/persistence/OpsConsoleMapper.java`：Ops mapper。
- `apps/server-java/src/main/java/com/intavern/ops/service/OpsConsoleService.java`：Ops 服务。
- `apps/server-java/src/main/resources/mapper/ops/OpsConsoleMapper.xml`：Ops SQL。

修改 Java 文件：

- `apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java`：增加 admin/audit/ops 错误码。
- `apps/server-java/src/main/java/com/intavern/common/security/WebMvcSecurityConfig.java`：注册 `AdminOnlyInterceptor`。
- `apps/server-java/src/main/java/com/intavern/auth/service/AuthService.java`：登录、注册、登出调用 `AuditService.log`。
- `apps/server-java/src/main/java/com/intavern/session/service/GameSessionService.java`：删除会话调用 `AuditService.log`。
- `apps/server-java/src/main/java/com/intavern/content/service/WorldTemplateService.java`：创建、更新、删除模板调用 `AuditService.log`。

修改前端：

- `apps/admin/src/services/api.ts`：支持 Java envelope、修复登录 body 字段、修复列表响应取 `items`。
- `apps/admin/src/pages/Dashboard.tsx`：兼容 `pipelineSummary/releaseSummary/deploymentSummary`。
- `apps/admin/src/pages/Users.tsx`：兼容 `{ items, total, page, limit }`。
- `apps/admin/src/pages/Sessions.tsx`：兼容 `{ items, total, page, limit }`。

新增测试：

- `apps/server-java/src/test/java/com/intavern/audit/service/AuditServiceTest.java`
- `apps/server-java/src/test/java/com/intavern/audit/api/AuditControllerTest.java`
- `apps/server-java/src/test/java/com/intavern/admin/service/AdminServiceTest.java`
- `apps/server-java/src/test/java/com/intavern/admin/api/AdminControllerTest.java`
- `apps/server-java/src/test/java/com/intavern/ops/api/OpsConsoleControllerTest.java`
- `apps/admin/src/services/__tests__/api-envelope.test.ts`

---

## Task 1：admin 权限标记和错误码

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/common/security/AdminOnly.java`
- 新增：`apps/server-java/src/main/java/com/intavern/common/security/AdminOnlyInterceptor.java`
- 修改：`apps/server-java/src/main/java/com/intavern/common/security/WebMvcSecurityConfig.java`
- 修改：`apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java`

**接口：**

- 消费：`RequestUserContext`、`CurrentUser`。
- 产出：所有后台 Controller 可使用 `@AdminOnly`。

- [ ] **Step 1：增加错误码**

```java
ADMIN_REQUIRED(403, "ADMIN_REQUIRED", "需要管理员权限"),
ADMIN_LAST_ADMIN_DOWNGRADE_FORBIDDEN(403, "ADMIN_LAST_ADMIN_DOWNGRADE_FORBIDDEN", "不能降级最后一个管理员"),
ADMIN_INVALID_ROLE(400, "ADMIN_INVALID_ROLE", "角色必须是 USER 或 ADMIN"),
AUDIT_QUERY_INVALID(400, "AUDIT_QUERY_INVALID", "审计查询参数不合法"),
OPS_CONSOLE_UNAVAILABLE(503, "OPS_CONSOLE_UNAVAILABLE", "运维控制台暂不可用");
```

- [ ] **Step 2：实现 `@AdminOnly`**

```java
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD, ElementType.TYPE})
public @interface AdminOnly {}
```

- [ ] **Step 3：实现拦截器**

`AdminOnlyInterceptor`：

- 读取 HandlerMethod。
- 方法或类存在 `@AdminOnly` 时执行检查。
- `RequestUserContext.require().isAdmin()` 为 false 时抛 `BusinessException(ErrorCode.ADMIN_REQUIRED)`。

- [ ] **Step 4：注册拦截器**

在 `WebMvcSecurityConfig` 注册 `AdminOnlyInterceptor`，拦截 `/api/**`。

- [ ] **Step 5：运行编译**

```bash
mvn -f apps/server-java/pom.xml -DskipTests compile
```

预期：编译通过。

- [ ] **Step 6：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/common/security apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java
git commit -m "feat(java): add admin access guard"
```

---

## Task 2：审计日志写入和查询

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/audit/**/*.java`
- 新增：`apps/server-java/src/main/resources/mapper/audit/AuditLogMapper.xml`
- 新增测试：`apps/server-java/src/test/java/com/intavern/audit/**/*.java`

**接口：**

- 消费：`JsonCodec`、`EntityIdGenerator`。
- 产出：`AuditService.log` 和 `GET /api/audit-logs`。

- [ ] **Step 1：定义审计命令和响应**

```java
public record AuditLogCommand(String action, String targetType, String targetId, String operatorUserId, String requestId, Map<String, Object> detail) {}
public record AuditQueryRequest(String operatorUserId, String targetType, String action, Instant from, Instant to, Integer page, Integer limit) {}
public record AuditLogPayload(String id, String operatorUserId, String action, String targetType, String targetId, String requestId, Object detailJson, Instant createdAt) {}
public record AuditQueryResponse(List<AuditLogPayload> items, int total) {}
```

- [ ] **Step 2：实现写入 SQL**

```xml
<insert id="insert">
  INSERT INTO "AuditLog" (
    "id", "operatorUserId", "action", "targetType", "targetId",
    "requestId", "detailJson", "createdAt"
  ) VALUES (
    #{id}, #{operatorUserId}, #{action}, #{targetType}, #{targetId},
    #{requestId}, CAST(#{detailJson} AS jsonb), CURRENT_TIMESTAMP
  )
</insert>
```

- [ ] **Step 3：实现查询 SQL**

查询支持：

- `operatorUserId`
- `targetType`
- `action`
- `from`
- `to`

排序：

```xml
ORDER BY "createdAt" DESC
LIMIT #{limit}
OFFSET #{offset}
```

- [ ] **Step 4：实现服务**

`AuditService.log(command)`：

- `detail` 为 null 时写 `CAST(NULL AS jsonb)`。
- 写入失败不吞异常；由调用方在非关键路径自行捕获。

`AuditService.query(request)`：

- `page=max(1,page or 1)`。
- `limit=max(1,limit or 50)`。
- 返回 `{ items, total }`。

- [ ] **Step 5：实现 Controller**

`AuditController`：

```java
@AdminOnly
@GetMapping("/api/audit-logs")
public ApiResponse<AuditQueryResponse> listLogs(...)
```

非 ADMIN 请求必须返回 `ADMIN_REQUIRED`。

- [ ] **Step 6：运行测试**

```bash
mvn -f apps/server-java/pom.xml -Dtest=AuditServiceTest,AuditControllerTest test
```

预期：全部通过。

- [ ] **Step 7：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/audit apps/server-java/src/main/resources/mapper/audit apps/server-java/src/test/java/com/intavern/audit
git commit -m "feat(java): migrate audit logs"
```

---

## Task 3：管理后台用户和会话接口

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/admin/**/*.java`
- 新增：`apps/server-java/src/main/resources/mapper/admin/AdminMapper.xml`
- 新增测试：`apps/server-java/src/test/java/com/intavern/admin/**/*.java`

**接口：**

- 消费：`AuditService`、`EntityIdGenerator`。
- 产出：`/api/admin/users`、`/api/admin/sessions`、`PATCH /api/admin/users/:id/role`、`DELETE /api/admin/sessions/:id`。

- [ ] **Step 1：实现用户列表 SQL**

```xml
<select id="selectUsers" resultType="com.intavern.admin.persistence.record.AdminUserRecord">
  SELECT "id", "email", "nickname", "role"::text AS "role", "createdAt", "lastLoginAt"
  FROM "User"
  ORDER BY "createdAt" DESC
  LIMIT #{limit}
  OFFSET #{offset}
</select>
```

- [ ] **Step 2：实现 session 列表 SQL**

返回字段必须包含 `turnCount` 和 `worldType`：

```xml
SELECT
  s."id",
  s."userId",
  s."status"::text AS "status",
  s."roundCount" AS "turnCount",
  s."createdAt",
  s."updatedAt",
  CASE WHEN w."type" = CAST('CUSTOM' AS "WorldTemplateType") THEN 'custom_world' ELSE w."theme" END AS "worldType"
FROM "GameSession" s
JOIN "WorldTemplate" w ON w."id" = s."worldTemplateId"
ORDER BY s."createdAt" DESC
LIMIT #{limit}
OFFSET #{offset}
```

- [ ] **Step 3：实现角色修改规则**

`AdminService.updateUserRole(id, role, operatorUserId)`：

- role 非 `USER`/`ADMIN` 抛 `ADMIN_INVALID_ROLE`。
- 用户不存在抛 `USER_NOT_FOUND`。
- 将 ADMIN 降级为 USER 前统计 ADMIN 数量。
- ADMIN 数量小于等于 1 时抛 `ADMIN_LAST_ADMIN_DOWNGRADE_FORBIDDEN`。
- 成功后写审计：`action=ADMIN_USER_ROLE_UPDATE`，`targetType=User`，`targetId=id`。

- [ ] **Step 4：实现删除会话规则**

`AdminService.deleteSession(id, operatorUserId)`：

- 不存在抛 `SESSION_NOT_FOUND`。
- 删除 `"GameSession"`。
- 写审计：`action=ADMIN_SESSION_DELETE`，`targetType=GameSession`，`targetId=id`。
- 返回 `{ ok: true, sessionId: id }`。

- [ ] **Step 5：实现 Controller**

所有方法标记 `@AdminOnly`：

```java
GET /api/admin/users
GET /api/admin/sessions
PATCH /api/admin/users/{id}/role
DELETE /api/admin/sessions/{id}
```

- [ ] **Step 6：运行测试**

```bash
mvn -f apps/server-java/pom.xml -Dtest=AdminServiceTest,AdminControllerTest test
```

预期：全部通过。

- [ ] **Step 7：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/admin apps/server-java/src/main/resources/mapper/admin apps/server-java/src/test/java/com/intavern/admin
git commit -m "feat(java): migrate admin APIs"
```

---

## Task 4：Ops 控制台接口

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/ops/**/*.java`
- 新增：`apps/server-java/src/main/resources/mapper/ops/OpsConsoleMapper.xml`
- 新增测试：`apps/server-java/src/test/java/com/intavern/ops/**/*.java`

**接口：**

- 消费：`PipelineRun`、`ReleaseVersion`、`DeploymentRecord`、`DeploymentTarget`。
- 产出：`/api/ops-console/overview|pipelines|releases|deployments`。

- [ ] **Step 1：实现 overview 查询**

overview 返回：

```java
public record OpsOverviewResponse(
    String environment,
    PipelineSummary pipelineSummary,
    ReleaseSummary releaseSummary,
    DeploymentSummary deploymentSummary,
    Map<String, Boolean> capabilities,
    String message
) {}
```

capabilities 固定：

```java
Map.of(
  "oneClickDeploy", true,
  "commitHistory", true,
  "buildStatus", true,
  "buildDuration", true,
  "releaseVersions", true,
  "deploymentAuditTrail", true,
  "rollback", true
)
```

- [ ] **Step 2：实现列表查询**

- pipelines：`ORDER BY "createdAt" DESC LIMIT 20`。
- releases：`ORDER BY "createdAt" DESC LIMIT 20`。
- deployments：join release、target、pipeline，`ORDER BY d."createdAt" DESC LIMIT 20`。

- [ ] **Step 3：实现 Controller**

全部标记 `@AdminOnly`：

```java
GET /api/ops-console/overview
GET /api/ops-console/pipelines
GET /api/ops-console/releases
GET /api/ops-console/deployments
```

- [ ] **Step 4：运行测试**

```bash
mvn -f apps/server-java/pom.xml -Dtest=OpsConsoleControllerTest test
```

预期：全部通过。

- [ ] **Step 5：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/ops apps/server-java/src/main/resources/mapper/ops apps/server-java/src/test/java/com/intavern/ops
git commit -m "feat(java): migrate ops console APIs"
```

---

## Task 5：admin 前端 Java envelope 兼容

**文件：**

- 修改：`apps/admin/src/services/api.ts`
- 修改：`apps/admin/src/pages/Dashboard.tsx`
- 修改：`apps/admin/src/pages/Users.tsx`
- 修改：`apps/admin/src/pages/Sessions.tsx`
- 新增：`apps/admin/src/services/__tests__/api-envelope.test.ts`

**接口：**

- 消费：Java `ApiResponse<T>`。
- 产出：admin 前端可继续使用 Java 后台。

- [ ] **Step 1：写 envelope 测试**

```ts
it('unwraps Java ApiResponse in admin apiFetch', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(JSON.stringify({
    code: 'SUCCESS',
    message: 'OK',
    data: { items: [{ id: 'user-1' }], total: 1, page: 1, limit: 20 }
  }), { status: 200, headers: { 'Content-Type': 'application/json' } })))

  await expect(apiFetch('/admin/users')).resolves.toEqual({
    items: [{ id: 'user-1' }],
    total: 1,
    page: 1,
    limit: 20
  })
})
```

- [ ] **Step 2：修改 `apiFetch`**

增加：

```ts
function unwrap<T>(body: unknown): T {
  if (body && typeof body === 'object' && 'code' in body && 'data' in body) {
    const envelope = body as { code: string; message?: string; data: T }
    if (envelope.code !== 'SUCCESS') {
      throw new Error(envelope.message || envelope.code)
    }
    return envelope.data
  }
  return body as T
}
```

成功响应改为：

```ts
return unwrap<T>(await res.json())
```

登录 body 改为：

```ts
body: JSON.stringify({ email: username, password })
```

登录响应从 envelope 解包后读取 `accessToken`。

- [ ] **Step 3：修复页面列表取值**

`Users.tsx` 和 `Sessions.tsx`：

- 如果返回数组，直接使用。
- 如果返回 `{ items }`，使用 `items`。

- [ ] **Step 4：运行前端测试**

```bash
npm test -- --run apps/admin/src/services/__tests__/api-envelope.test.ts
npm run typecheck
```

预期：全部通过。

- [ ] **Step 5：提交**

```bash
git add apps/admin/src/services/api.ts apps/admin/src/pages/Dashboard.tsx apps/admin/src/pages/Users.tsx apps/admin/src/pages/Sessions.tsx apps/admin/src/services/__tests__/api-envelope.test.ts
git commit -m "fix(admin): support Java API envelope"
```

---

## Task 6：Phase 5 集成验收

**文件：**

- 修改：无新增业务文件。

**接口：**

- 消费：Task 1-5 全部产物。
- 产出：管理后台和审计接口可在 Java 后台本地验证。

- [ ] **Step 1：运行测试**

```bash
mvn -f apps/server-java/pom.xml test
npm test -- --run apps/admin/src/services/__tests__/api-envelope.test.ts
npm run typecheck
```

预期：全部通过。

- [ ] **Step 2：验证审计 admin-only**

```bash
curl -i -sS http://127.0.0.1:3000/api/audit-logs \
  -H "Authorization: Bearer $USER_ACCESS_TOKEN"
```

预期：HTTP 403，`code=ADMIN_REQUIRED`。

- [ ] **Step 3：验证管理后台用户列表**

```bash
curl -sS http://127.0.0.1:3000/api/admin/users \
  -H "Authorization: Bearer $ADMIN_ACCESS_TOKEN"
```

预期：`code=SUCCESS`，`data.items` 为数组。

- [ ] **Step 4：验证 Ops overview**

```bash
curl -sS http://127.0.0.1:3000/api/ops-console/overview \
  -H "Authorization: Bearer $ADMIN_ACCESS_TOKEN"
```

预期：`data.environment=local`，`data.capabilities.rollback=true`。

- [ ] **Step 5：提交验收记录**

```bash
git status --short
git commit --allow-empty -m "test(java): verify admin audit ops phase"
```

---

## 自查结果

- 设计覆盖：本计划覆盖审计查询、后台用户列表、会话列表、角色修改、后台删除会话、Ops overview 和列表。
- 安全补强：Ops 控制台从未鉴权改为 admin-only。
- 前端兼容：admin 前端会解包 Java envelope，也兼容 NestJS 直出。
- 暂缓内容：真实 Jenkins 同步、发布创建和回滚执行不在当前 NestJS 里，本计划只迁移已有占位控制台语义。

---

## 执行交接

Plan complete and saved to `docs/superpowers/plans/2026-07-08-java-backend-phase5-admin-audit-ops.md`. Two execution options:

**1. Subagent-Driven（推荐）** - 每个 task 派发一个新 subagent，我在 task 之间 review。

**2. Inline Execution** - 在当前会话里使用 `superpowers:executing-plans` 执行，按 task 批量推进。

建议执行顺序：Phase 0 → Phase 1 → Phase 2 → Phase 3 → Phase 4 → Phase 5。

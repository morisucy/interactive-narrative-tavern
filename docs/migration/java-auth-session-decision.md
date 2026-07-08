# Java 认证会话决策记录

**状态：** 已采纳

**适用范围：** Java 后台 Phase 1 到 Phase 7。

## 背景

当前 NestJS 后台已经把 access token 和 refresh token 的 SHA-256 hex 存在 `"AuthSession"` 中。Java 迁移需要兼容现有前端契约、cookie 形态和数据库数据，同时后续后台权限体系计划使用 Sa-Token。

如果 Phase 1 同时让 Sa-Token 和 `"AuthSession"` 各自判断登录态，会出现两套 session 事实源：refresh、logout、token 轮换和后台权限判断可能互相绕开。

## 决策

Phase 1 的唯一登录态事实源是 PostgreSQL `"AuthSession"`。

- Bearer access token 进入 Java 后，先做 SHA-256 hex，再查询 `"AuthSession"."sessionTokenHash"`。
- refresh token 只从 `refresh_token` httpOnly cookie 读取，做 SHA-256 hex 后查询 `"AuthSession"."refreshTokenHash"`。
- session 是否有效由 `"AuthSession"."status"`、`"expiresAt"`、`"accessTokenExpiresAt"` 和 `"lastActiveAt"` 判断。
- `BearerAuthInterceptor` 校验成功后写入 `RequestUserContext`。
- Controller 和 Service 读取当前用户时只使用 `RequestUserContext` 或由它派生的 `CurrentUser`。

Sa-Token 在 Phase 1 不签发、不存储、不校验本系统 token。

## Sa-Token 使用边界

允许：

- 保留 Sa-Token 依赖，为 Phase 5 后台权限注解和权限判断做准备。
- 在 Phase 5 之后创建 AuthSession-backed adapter，把 Sa-Token 的权限判断委托给 Java 查询到的角色、权限、菜单能力。
- 使用 Sa-Token 的注解风格表达权限意图，但权限数据必须来自 `"RoleDefinition"`、`"Permission"`、`"RolePermission"`、`"UserRoleAssignment"`。

禁止：

- 禁止调用 `StpUtil.login()` 签发本系统登录态。
- 禁止调用 `StpUtil.logout()` 作为唯一登出逻辑。
- 禁止调用 `StpUtil.checkLogin()` 判断本系统是否登录。
- 禁止依赖 Sa-Token 内部 session 保存 userId、role、permission。
- 禁止绕过 `"AuthSession"` 刷新或吊销 token。

## 推荐适配形态

Phase 5 如果接入 Sa-Token 权限注解，新增一个窄适配层：

```text
BearerAuthInterceptor
  -> AuthService.authenticateAccessToken()
  -> AuthSessionMapper.selectByAccessTokenHash()
  -> AuthUserMapper.selectCapabilities()
  -> RequestUserContext.set(CurrentUser)
  -> SaTokenPermissionAdapter.hasPermission(CurrentUser, permissionCode)
```

适配层只能读 `CurrentUser` 和 Java mapper 查询结果，不能写 Sa-Token session。

## 验收规则

- `rg -n "StpUtil\\.(login|logout|checkLogin)" apps/server-java/src/main/java` 在 Phase 1 必须无输出。
- refresh/logout 测试必须断言 `"AuthSession"` 行状态或 hash 已更新。
- admin 权限测试必须证明权限来自数据库绑定关系，而不是 Sa-Token 内存 session。

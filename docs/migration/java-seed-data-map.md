# Java Seed 数据映射

**来源：**

- `apps/api/src/scripts/seed-commercial-foundation.ts`
- `apps/api/src/scripts/seed-ops-console.ts`

**用途：** Phase 6 Java seed 必须按本文档覆盖当前 NestJS/Prisma seed 的核心数据，并保持幂等。

## 角色

| code | name | userRole | description |
| --- | --- | --- | --- |
| ADMIN | 超级管理员 | ADMIN | 拥有系统全部管理权限 |
| TESTER | 测试账号 | TESTER | 拥有完整产品功能和受控后台只读能力 |
| USER | 普通用户 | USER | 拥有基础玩家能力 |

## 权限

| code | name | module | description |
| --- | --- | --- | --- |
| auth.me.read | 查看当前登录态 | AUTH | 读取当前用户的能力载荷和资料摘要 |
| user.read | 查看用户列表 | USER | 查看后台用户列表和详情 |
| user.manage | 管理用户 | USER | 编辑用户状态、资料与账号属性 |
| role.read | 查看角色权限 | USER | 查看角色、权限、绑定关系 |
| role.manage | 管理角色权限 | USER | 调整角色、权限和分配关系 |
| feature.read | 查看功能开关 | SYSTEM | 查看功能开关目录和分配结果 |
| feature.manage | 管理功能开关 | SYSTEM | 编辑用户功能开关和策略 |
| quota.read | 查看配额 | SYSTEM | 查看用户配额和套餐方案 |
| quota.manage | 管理配额 | SYSTEM | 编辑配额方案和用户绑定 |
| game.play | 进行游戏 | GAME | 进入玩家游戏流程并生成回合 |
| game.session.read | 查看会话 | GAME | 查看会话详情和回合记录 |
| game.session.manage | 管理会话 | GAME | 在后台终止、归档或导出会话 |
| world.read | 查看世界模板 | WORLD | 查看预设和自定义世界数据 |
| world.manage | 管理世界模板 | WORLD | 编辑世界模板、上下架和审核 |
| moderation.read | 查看审核工作台 | MODERATION | 查看审核案件和命中记录 |
| moderation.manage | 处理审核案件 | MODERATION | 处理内容审核、封禁和复核 |
| ops.console.read | 查看运维控制台 | OPS | 查看发布、流水线、部署记录 |
| ops.deploy.trigger | 触发部署 | OPS | 手动触发构建和部署动作 |
| release.read | 查看版本记录 | OPS | 查看版本、提交和部署对应关系 |
| audit.read | 查看审计日志 | SYSTEM | 查看高权限操作审计日志 |

## 角色权限矩阵

| role | permissions |
| --- | --- |
| ADMIN | 全部权限 |
| TESTER | auth.me.read, user.read, role.read, feature.read, quota.read, game.play, game.session.read, world.read, moderation.read, ops.console.read, release.read, audit.read |
| USER | auth.me.read, game.play, game.session.read, world.read |

## 功能开关

| code | name | category | defaultEnabled | description |
| --- | --- | --- | --- | --- |
| gameplay.core | 基础冒险流程 | GAMEPLAY | true | 允许进入基础冒险、创建角色和推进剧情 |
| gameplay.custom-world | 自定义世界 | CONTENT | false | 允许上传或生成自定义世界设定 |
| gameplay.history-export | 存档导出 | GAMEPLAY | false | 允许发起冒险存档导出任务 |
| gameplay.premium-models | 高级模型 | EXPERIMENT | false | 允许使用更高成本模型或实验模型 |
| admin.portal | 后台管理入口 | ADMIN | false | 允许访问后台管理面板 |
| ops.console | 运维控制台 | OPS | false | 允许访问流水线、版本和部署控制台 |

## QuotaPlan

| code | name | dailyTurnLimit | dailyTokenLimit | maxCharacterCount | maxActiveSessionCount | canUploadCustomWorld | canUsePremiumModels |
| --- | --- | ---: | ---: | ---: | ---: | --- | --- |
| FREE | 基础免费版 | 30 | 60000 | 3 | 5 | false | false |
| TESTER_FULL | 测试全量版 | 999 | 3000000 | 99 | 99 | true | true |
| ADMIN_FULL | 超管全量版 | 9999 | 9000000 | 999 | 999 | true | true |

## 默认账号

| email | nickname | displayName | password | roleCode | userRole | planCode | features |
| --- | --- | --- | --- | --- | --- | --- | --- |
| admin@example.com | admin | 系统超管 | Admin123456! | ADMIN | ADMIN | ADMIN_FULL | gameplay.core, gameplay.custom-world, gameplay.history-export, gameplay.premium-models, admin.portal, ops.console |
| tester@example.com | tester | 产品测试 | Tester123456! | TESTER | TESTER | TESTER_FULL | gameplay.core, gameplay.custom-world, gameplay.history-export, gameplay.premium-models, admin.portal, ops.console |
| user@example.com | user | 普通玩家 | User123456! | USER | USER | FREE | gameplay.core |

Phase 6 的 Java seed 允许用 `DEFAULT_ADMIN_EMAIL` 和 `DEFAULT_ADMIN_PASSWORD` 覆盖 admin 账号邮箱和密码，但本地回归必须仍能按上表创建三类账号。密码必须使用 Phase 1 的 `PasswordHasher`。

## 用户关联数据

每个默认账号必须写入：

- `"User"`：`email`、`nickname`、`passwordHash`、`role`、`status=ACTIVE`、`registerSource=ADMIN_CREATED`。
- `"PlayerProfile"`：`displayName`、`locale=zh-CN`、`timezone=Asia/Shanghai`、`preferencesJson.seeded=true`、`preferencesJson.source=seed-commercial-foundation`。
- `"UserAuthProvider"`：`provider=LOCAL`、`providerUserId=email`、`providerMetaJson.seeded=true`。
- `"UserRoleAssignment"`：ADMIN 来源为 `SYSTEM`，TESTER/USER 来源为 `ADMIN` 且 `assignedById` 指向 admin。
- `"UserFeatureAssignment"`：按默认账号的 features 写入，`enabled=true`。
- `"QuotaPlanAssignment"`：按 planCode 写入当前有效套餐。
- `"UserQuota"`：按 planCode 展开当前有效额度快照。

## AdminMenu

顶层和分组：

| code | name | path | icon | menuType | sortNo | requiredPermissionCode | parent |
| --- | --- | --- | --- | --- | ---: | --- | --- |
| dashboard | 仪表盘 | /admin/dashboard | layout-dashboard | PAGE | 10 | auth.me.read | null |
| system | 系统管理 | /admin/system | shield | GROUP | 20 | null | null |
| content | 内容管理 | /admin/content | book-open | GROUP | 30 | null | null |
| ops | 运维发布 | /admin/ops | rocket | GROUP | 40 | null | null |

页面菜单：

| code | name | path | icon | parent | sortNo | requiredPermissionCode |
| --- | --- | --- | --- | --- | ---: | --- |
| audit | 审计日志 | /admin/audit | file-search | dashboard | 11 | audit.read |
| users | 用户管理 | /admin/users | users | system | 21 | user.read |
| roles | 角色权限 | /admin/roles | badge-check | system | 22 | role.read |
| features | 功能开关 | /admin/features | toggle-right | system | 23 | feature.read |
| quotas | 配额方案 | /admin/quotas | gauge | system | 24 | quota.read |
| worlds | 世界模板 | /admin/worlds | map | content | 31 | world.read |
| sessions | 冒险会话 | /admin/sessions | scroll-text | content | 32 | game.session.read |
| moderation | 审核工作台 | /admin/moderation | shield-alert | content | 33 | moderation.read |
| ops-console | 流水线控制台 | /admin/ops/console | workflow | ops | 41 | ops.console.read |
| releases | 版本记录 | /admin/ops/releases | git-branch | ops | 42 | release.read |

所有菜单 `isVisible=true`，`createdById` 指向 admin 用户。页面菜单 `menuType=PAGE`。

## Ops Console 样例数据

DeploymentTarget：

| name | environment | baseUrl | deployType | isActive |
| --- | --- | --- | --- | --- |
| local-stack | LOCAL | http://localhost:3000 | DOCKER_COMPOSE | true |

ReleaseVersion：

| versionCode | gitCommitSha | title | releaseNote |
| --- | --- | --- | --- |
| v0.1.0-local | local-dev-bootstrap | Local bootstrap release | Initial local infrastructure, Prisma schema, API skeleton, and ops console placeholders. |

PipelineRun：

| pipelineName | triggerType | gitBranch | gitCommitSha | gitCommitMessage | status | durationMs | buildLogUrl |
| --- | --- | --- | --- | --- | --- | ---: | --- |
| local-bootstrap | MANUAL | local | local-dev-bootstrap | Bootstrap local full-stack environment | SUCCEEDED | 70000 | local://bootstrap/logs |

`rawPayloadJson`：

```json
{
  "source": "seed-script",
  "description": "Synthetic local bootstrap pipeline run"
}
```

DeploymentRecord：

| status | durationMs | detailJson.services |
| --- | ---: | --- |
| SUCCEEDED | 45000 | postgres, redis, minio, api |

`detailJson` 必须包含：

```json
{
  "deployedBy": "seed-script",
  "services": ["postgres", "redis", "minio", "api"],
  "notes": "Initial local deployment record for ops console development"
}
```

## 幂等规则

- Permission、RoleDefinition、FeatureFlag、QuotaPlan、AdminMenu 使用 `code` upsert。
- User 使用 `email` upsert。
- UserAuthProvider 使用 `provider + providerUserId` upsert。
- RolePermission 使用 `roleId + permissionId` upsert。
- UserRoleAssignment 使用 `userId + roleId` upsert。
- UserFeatureAssignment 使用 `userId + featureId` upsert。
- QuotaPlanAssignment 和 UserQuota 只保留当前有效记录，`effectiveTo IS NULL`。
- Ops sample 的 DeploymentTarget 使用 `name + environment` upsert，ReleaseVersion 使用 `versionCode` upsert，PipelineRun 避免重复创建同一 `pipelineName + gitCommitSha`。

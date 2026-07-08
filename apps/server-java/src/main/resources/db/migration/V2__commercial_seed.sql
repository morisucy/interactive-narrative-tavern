-- Java-owned commercial foundation seed.
-- Keep this script idempotent: local rebuilds and CI databases may run it more than once.

INSERT INTO "Permission" ("id", "code", "name", "module", "description", "createdAt", "updatedAt") VALUES
  ('perm-auth-me-read', 'auth.me.read', '查看当前登录态', 'AUTH', '读取当前用户的能力载荷和资料摘要', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-user-read', 'user.read', '查看用户列表', 'USER', '查看后台用户列表和详情', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-user-manage', 'user.manage', '管理用户', 'USER', '编辑用户状态、资料与账号属性', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-game-play', 'game.play', '进行游戏', 'GAME', '进入玩家游戏流程并生成回合', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-game-session-read', 'game.session.read', '查看会话', 'GAME', '查看会话详情和回合记录', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-game-session-manage', 'game.session.manage', '管理会话', 'GAME', '在后台终止、归档或导出会话', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-world-read', 'world.read', '查看世界模板', 'WORLD', '查看预设和自定义世界数据', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-world-manage', 'world.manage', '管理世界模板', 'WORLD', '编辑世界模板、上下架和审核', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-audit-read', 'audit.read', '查看审计日志', 'SYSTEM', '查看高权限操作审计日志', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-ops-console-read', 'ops.console.read', '查看运维控制台', 'OPS', '查看发布、流水线、部署记录', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-ops-deploy-trigger', 'ops.deploy.trigger', '触发部署', 'OPS', '手动触发构建和部署动作', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-release-read', 'release.read', '查看版本记录', 'OPS', '查看版本、提交和部署对应关系', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT ("code") DO UPDATE SET
  "name" = EXCLUDED."name",
  "module" = EXCLUDED."module",
  "description" = EXCLUDED."description",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "RoleDefinition" ("id", "code", "name", "description", "isSystem", "createdAt", "updatedAt") VALUES
  ('role-admin', 'ADMIN', '超级管理员', '拥有系统全部管理权限', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('role-tester', 'TESTER', '测试账号', '拥有完整产品功能和受控后台只读能力', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('role-user', 'USER', '普通用户', '拥有基础玩家能力', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT ("code") DO UPDATE SET
  "name" = EXCLUDED."name",
  "description" = EXCLUDED."description",
  "isSystem" = EXCLUDED."isSystem",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
SELECT 'rp-admin-' || p."code", 'role-admin', p."id", CURRENT_TIMESTAMP
FROM "Permission" p
ON CONFLICT ("roleId", "permissionId") DO NOTHING;

INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
SELECT 'rp-tester-' || p."code", 'role-tester', p."id", CURRENT_TIMESTAMP
FROM "Permission" p
WHERE p."code" IN (
  'auth.me.read',
  'game.play',
  'game.session.read',
  'world.read',
  'ops.console.read',
  'release.read'
)
ON CONFLICT ("roleId", "permissionId") DO NOTHING;

INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
SELECT 'rp-user-' || p."code", 'role-user', p."id", CURRENT_TIMESTAMP
FROM "Permission" p
WHERE p."code" IN (
  'auth.me.read',
  'game.play',
  'game.session.read',
  'world.read'
)
ON CONFLICT ("roleId", "permissionId") DO NOTHING;

INSERT INTO "FeatureFlag" ("id", "code", "name", "description", "category", "defaultEnabled", "createdAt", "updatedAt") VALUES
  ('feature-gameplay-core', 'gameplay.core', '基础冒险流程', '允许进入基础冒险、创建角色和推进剧情', 'GAMEPLAY', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('feature-gameplay-custom-world', 'gameplay.custom-world', '自定义世界', '允许上传或生成自定义世界设定', 'CONTENT', false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('feature-gameplay-history-export', 'gameplay.history-export', '存档导出', '允许发起冒险存档导出任务', 'GAMEPLAY', false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('feature-gameplay-premium-models', 'gameplay.premium-models', '高级模型', '允许使用更高成本模型或实验模型', 'EXPERIMENT', false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('feature-admin-portal', 'admin.portal', '后台管理入口', '允许访问后台管理面板', 'ADMIN', false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('feature-ops-console', 'ops.console', '运维控制台', '允许访问流水线、版本和部署控制台', 'OPS', false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT ("code") DO UPDATE SET
  "name" = EXCLUDED."name",
  "description" = EXCLUDED."description",
  "category" = EXCLUDED."category",
  "defaultEnabled" = EXCLUDED."defaultEnabled",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "QuotaPlan" (
  "id", "code", "name", "description", "dailyTurnLimit", "dailyTokenLimit",
  "maxCharacterCount", "maxActiveSessionCount", "canUploadCustomWorld",
  "canUsePremiumModels", "createdAt", "updatedAt"
) VALUES
  ('quota-free', 'FREE', '基础免费版', '普通用户基础配额', 30, 60000, 3, 5, false, false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('quota-tester-full', 'TESTER_FULL', '测试全量版', '测试账号使用的高配额方案', 999, 3000000, 99, 99, true, true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('quota-admin-full', 'ADMIN_FULL', '超管全量版', '管理员维护与验收使用的无限制方案', 9999, 9000000, 999, 999, true, true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT ("code") DO UPDATE SET
  "name" = EXCLUDED."name",
  "description" = EXCLUDED."description",
  "dailyTurnLimit" = EXCLUDED."dailyTurnLimit",
  "dailyTokenLimit" = EXCLUDED."dailyTokenLimit",
  "maxCharacterCount" = EXCLUDED."maxCharacterCount",
  "maxActiveSessionCount" = EXCLUDED."maxActiveSessionCount",
  "canUploadCustomWorld" = EXCLUDED."canUploadCustomWorld",
  "canUsePremiumModels" = EXCLUDED."canUsePremiumModels",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "User" ("id", "email", "nickname", "passwordHash", "role", "status", "registerSource", "createdAt", "updatedAt") VALUES
  ('user-admin', 'admin@example.com', 'admin', 'scrypt$db735458867474ed$2815440fe9444c4cad127f6c686a126a0162e183bbaedf0b3459a54eaa600aedbbe6e8a5d20955e89414b6d6f7d1cc2c62958b5d9d781ab81309d5feb158a4b8', 'ADMIN', 'ACTIVE', 'LOCAL', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('user-tester', 'tester@example.com', 'tester', 'scrypt$7c86824441d27285$6d22dfa4b3c565d037d8df518a88569be667b7ddfa2201fd425874638d257d90b7433e1a7fba603dc566bc6e56973c7df21b5d7ab4e3b40d2015d864d5520cdf', 'TESTER', 'ACTIVE', 'LOCAL', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('user-normal', 'user@example.com', 'user', 'scrypt$5e2b7e4992c462c9$903c72f632727f70ae877a34df5aa536cfef75419798ae91c312052b3698e414a36cfebf0356862d2523f26ea30f7b16ef4f8ba2365fec17acdb1d5fcbc8eb1b', 'USER', 'ACTIVE', 'LOCAL', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT ("email") DO UPDATE SET
  "nickname" = EXCLUDED."nickname",
  "passwordHash" = EXCLUDED."passwordHash",
  "role" = EXCLUDED."role",
  "status" = EXCLUDED."status",
  "registerSource" = EXCLUDED."registerSource",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "PlayerProfile" ("id", "userId", "displayName", "locale", "timezone", "createdAt", "updatedAt") VALUES
  ('profile-admin', 'user-admin', '系统超管', 'zh-CN', 'Asia/Shanghai', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('profile-tester', 'user-tester', '产品测试', 'zh-CN', 'Asia/Shanghai', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('profile-user', 'user-normal', '普通玩家', 'zh-CN', 'Asia/Shanghai', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT ("userId") DO UPDATE SET
  "displayName" = EXCLUDED."displayName",
  "locale" = EXCLUDED."locale",
  "timezone" = EXCLUDED."timezone",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "UserAuthProvider" ("id", "userId", "provider", "providerUserId", "createdAt") VALUES
  ('auth-provider-admin', 'user-admin', 'LOCAL', 'admin@example.com', CURRENT_TIMESTAMP),
  ('auth-provider-tester', 'user-tester', 'LOCAL', 'tester@example.com', CURRENT_TIMESTAMP),
  ('auth-provider-user', 'user-normal', 'LOCAL', 'user@example.com', CURRENT_TIMESTAMP)
ON CONFLICT ("provider", "providerUserId") DO NOTHING;

INSERT INTO "UserRoleAssignment" ("id", "userId", "roleId", "assignmentSource", "assignedAt") VALUES
  ('ura-admin', 'user-admin', 'role-admin', 'SYSTEM', CURRENT_TIMESTAMP),
  ('ura-tester', 'user-tester', 'role-tester', 'SYSTEM', CURRENT_TIMESTAMP),
  ('ura-user', 'user-normal', 'role-user', 'SYSTEM', CURRENT_TIMESTAMP)
ON CONFLICT ("userId", "roleId") DO NOTHING;

INSERT INTO "UserQuota" (
  "id", "userId", "planCode", "dailyTurnLimit", "dailyTokenLimit",
  "maxCharacterCount", "maxActiveSessionCount", "canUploadCustomWorld",
  "canUsePremiumModels", "effectiveFrom", "createdAt", "updatedAt"
) VALUES
  ('uq-admin', 'user-admin', 'ADMIN_FULL', 9999, 9000000, 999, 999, true, true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('uq-tester', 'user-tester', 'TESTER_FULL', 999, 3000000, 99, 99, true, true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('uq-user', 'user-normal', 'FREE', 30, 60000, 3, 5, false, false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT ("id") DO UPDATE SET
  "dailyTurnLimit" = EXCLUDED."dailyTurnLimit",
  "dailyTokenLimit" = EXCLUDED."dailyTokenLimit",
  "maxCharacterCount" = EXCLUDED."maxCharacterCount",
  "maxActiveSessionCount" = EXCLUDED."maxActiveSessionCount",
  "canUploadCustomWorld" = EXCLUDED."canUploadCustomWorld",
  "canUsePremiumModels" = EXCLUDED."canUsePremiumModels",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "QuotaPlanAssignment" ("id", "userId", "quotaPlanId", "assignmentSource", "effectiveFrom", "createdAt", "updatedAt") VALUES
  ('qpa-admin', 'user-admin', 'quota-admin-full', 'SYSTEM', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('qpa-tester', 'user-tester', 'quota-tester-full', 'SYSTEM', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('qpa-user', 'user-normal', 'quota-free', 'SYSTEM', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT ("id") DO UPDATE SET
  "quotaPlanId" = EXCLUDED."quotaPlanId",
  "assignmentSource" = EXCLUDED."assignmentSource",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "UserFeatureAssignment" ("id", "userId", "featureId", "enabled", "assignmentSource", "assignedAt")
SELECT 'ufa-admin-' || f."code", 'user-admin', f."id", true, 'SYSTEM', CURRENT_TIMESTAMP
FROM "FeatureFlag" f
WHERE f."code" IN ('gameplay.core', 'gameplay.custom-world', 'gameplay.history-export', 'gameplay.premium-models', 'admin.portal', 'ops.console')
ON CONFLICT ("userId", "featureId") DO UPDATE SET "enabled" = EXCLUDED."enabled";

INSERT INTO "UserFeatureAssignment" ("id", "userId", "featureId", "enabled", "assignmentSource", "assignedAt")
SELECT 'ufa-tester-' || f."code", 'user-tester', f."id", true, 'SYSTEM', CURRENT_TIMESTAMP
FROM "FeatureFlag" f
WHERE f."code" IN ('gameplay.core', 'gameplay.custom-world', 'gameplay.history-export', 'gameplay.premium-models', 'admin.portal', 'ops.console')
ON CONFLICT ("userId", "featureId") DO UPDATE SET "enabled" = EXCLUDED."enabled";

INSERT INTO "UserFeatureAssignment" ("id", "userId", "featureId", "enabled", "assignmentSource", "assignedAt")
SELECT 'ufa-user-' || f."code", 'user-normal', f."id", true, 'SYSTEM', CURRENT_TIMESTAMP
FROM "FeatureFlag" f
WHERE f."code" IN ('gameplay.core')
ON CONFLICT ("userId", "featureId") DO UPDATE SET "enabled" = EXCLUDED."enabled";

INSERT INTO "AdminMenu" ("id", "code", "name", "path", "icon", "parentId", "menuType", "sortNo", "requiredPermissionCode", "isVisible", "createdAt", "updatedAt") VALUES
  ('menu-dashboard', 'dashboard', '总览', '/admin', 'layout-dashboard', NULL, 'PAGE', 1, 'ops.console.read', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('menu-users', 'users', '用户管理', '/admin/users', 'users', NULL, 'PAGE', 10, 'user.read', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('menu-sessions', 'sessions', '会话管理', '/admin/sessions', 'scroll-text', NULL, 'PAGE', 20, 'game.session.read', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('menu-ops', 'ops', '运维控制台', '/admin/ops', 'workflow', NULL, 'GROUP', 40, 'ops.console.read', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('menu-ops-console', 'ops-console', '流水线控制台', '/admin/ops/console', 'workflow', 'menu-ops', 'PAGE', 41, 'ops.console.read', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('menu-releases', 'releases', '版本记录', '/admin/ops/releases', 'git-branch', 'menu-ops', 'PAGE', 42, 'release.read', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT ("code") DO UPDATE SET
  "name" = EXCLUDED."name",
  "path" = EXCLUDED."path",
  "icon" = EXCLUDED."icon",
  "parentId" = EXCLUDED."parentId",
  "menuType" = EXCLUDED."menuType",
  "sortNo" = EXCLUDED."sortNo",
  "requiredPermissionCode" = EXCLUDED."requiredPermissionCode",
  "isVisible" = EXCLUDED."isVisible",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "DeploymentTarget" ("id", "name", "environment", "baseUrl", "deployType", "isActive", "createdAt", "updatedAt") VALUES
  ('deploy-target-local', 'local-stack', 'LOCAL', 'http://localhost:3000', 'DOCKER_COMPOSE', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT ("name", "environment") DO UPDATE SET
  "baseUrl" = EXCLUDED."baseUrl",
  "deployType" = EXCLUDED."deployType",
  "isActive" = EXCLUDED."isActive",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "ReleaseVersion" ("id", "versionCode", "gitCommitSha", "title", "releaseNote", "createdAt", "updatedAt") VALUES
  ('release-local-bootstrap', 'v0.1.0-local', 'local-dev-bootstrap', 'Local bootstrap release', 'Initial local Java backend, database schema, and ops console sample data.', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT ("versionCode") DO UPDATE SET
  "gitCommitSha" = EXCLUDED."gitCommitSha",
  "title" = EXCLUDED."title",
  "releaseNote" = EXCLUDED."releaseNote",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "PipelineRun" (
  "id", "pipelineName", "triggerType", "gitBranch", "gitCommitSha", "gitCommitMessage",
  "status", "startedAt", "finishedAt", "durationMs", "buildLogUrl", "rawPayloadJson",
  "createdAt", "updatedAt"
) VALUES
  ('pipeline-local-bootstrap', 'local-bootstrap', 'MANUAL', 'local', 'local-dev-bootstrap', 'Bootstrap local full-stack environment', 'SUCCEEDED', CURRENT_TIMESTAMP - INTERVAL '90 seconds', CURRENT_TIMESTAMP - INTERVAL '20 seconds', 70000, 'local://bootstrap/logs', '{"source":"flyway-seed","description":"Synthetic local bootstrap pipeline run"}'::jsonb, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT ("id") DO UPDATE SET
  "status" = EXCLUDED."status",
  "finishedAt" = EXCLUDED."finishedAt",
  "durationMs" = EXCLUDED."durationMs",
  "rawPayloadJson" = EXCLUDED."rawPayloadJson",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "DeploymentRecord" (
  "id", "releaseVersionId", "pipelineRunId", "deploymentTargetId", "status",
  "startedAt", "finishedAt", "durationMs", "detailJson", "createdAt", "updatedAt"
) VALUES
  ('deployment-local-bootstrap', 'release-local-bootstrap', 'pipeline-local-bootstrap', 'deploy-target-local', 'SUCCEEDED', CURRENT_TIMESTAMP - INTERVAL '60 seconds', CURRENT_TIMESTAMP - INTERVAL '15 seconds', 45000, '{"deployedBy":"flyway-seed","services":["postgres","redis","minio","java-api"],"notes":"Initial local deployment record for ops console development"}'::jsonb, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT ("id") DO UPDATE SET
  "status" = EXCLUDED."status",
  "finishedAt" = EXCLUDED."finishedAt",
  "durationMs" = EXCLUDED."durationMs",
  "detailJson" = EXCLUDED."detailJson",
  "updatedAt" = CURRENT_TIMESTAMP;

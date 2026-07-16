-- Java-owned production Reference Data.
-- Accounts, examples, and operational facts are intentionally created outside Flyway.

INSERT INTO "Permission" ("id", "code", "name", "module", "description", "createdAt", "updatedAt") VALUES
  ('perm-auth-me-read', 'auth.me.read', '查看当前登录态', 'AUTH', '读取当前用户的能力载荷和资料摘要', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-account-read', 'account.read', '查看账号列表', 'USER', '查看后台账号列表和详情', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-account-manage', 'account.manage', '管理账号', 'USER', '编辑账号状态与受控支持属性', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-access-role-assign', 'access.role.assign', '分配账号角色', 'SYSTEM', '增删账号的角色分配', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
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

INSERT INTO "AdminMenu" ("id", "code", "name", "path", "icon", "parentId", "menuType", "sortNo", "requiredPermissionCode", "isVisible", "createdAt", "updatedAt") VALUES
  ('menu-dashboard', 'dashboard', '总览', '/admin', 'layout-dashboard', NULL, 'PAGE', 1, 'ops.console.read', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('menu-users', 'accounts', '账号管理', '/admin/accounts', 'users', NULL, 'PAGE', 10, 'account.read', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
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

UPDATE "Permission"
SET
  "code" = 'adventure.play',
  "name" = '推进冒险',
  "description" = '进入玩家 Adventure 流程并提交 Player Intent',
  "updatedAt" = CURRENT_TIMESTAMP
WHERE "code" = 'game.play';

UPDATE "Permission"
SET
  "code" = 'adventure.read',
  "name" = '查看冒险',
  "description" = '只读查看 Adventure 状态和 Turn 摘要',
  "updatedAt" = CURRENT_TIMESTAMP
WHERE "code" = 'game.session.read';

UPDATE "AdminMenu"
SET
  "code" = 'adventures',
  "name" = '冒险观察',
  "path" = '/admin/adventures',
  "requiredPermissionCode" = 'adventure.read',
  "updatedAt" = CURRENT_TIMESTAMP
WHERE "code" = 'sessions';

DELETE FROM "Permission"
WHERE "code" IN ('game.session.manage', 'ops.deploy.trigger');

DELETE FROM "RoleTemplateMenuGrant" grant_row
USING "RoleTemplate" template, "ClientMenu" menu, "ClientApplication" application
WHERE grant_row."roleTemplateId" = template."id"
  AND grant_row."menuId" = menu."id"
  AND menu."clientApplicationId" = application."id"
  AND template."code" = 'SUPPORT'
  AND application."code" <> 'ADMIN_CONSOLE';

UPDATE "ClientMenu"
SET "requiredPermissionCode" = NULL, "updatedAt" = CURRENT_TIMESTAMP
WHERE "id" = 'client-menu-player-adventures';

DELETE FROM "ClientMenu"
WHERE "id" IN ('client-menu-admin-overview', 'client-menu-admin-operations');

DELETE FROM "AdminMenu"
WHERE "code" IN ('dashboard', 'ops', 'ops-console', 'releases');

DELETE FROM "RolePermission" assignment
USING "RoleDefinition" role, "Permission" permission
WHERE assignment."roleId" = role."id"
  AND assignment."permissionId" = permission."id"
  AND role."code" = 'USER'
  AND permission."code" = 'adventure.read';

DELETE FROM "RoleTemplatePermission" assignment
USING "RoleTemplate" template, "Permission" permission
WHERE assignment."roleTemplateId" = template."id"
  AND assignment."permissionId" = permission."id"
  AND template."code" = 'PLAYER_BASELINE'
  AND permission."code" = 'adventure.read';

DELETE FROM "Permission"
WHERE "code" IN (
  'account.manage',
  'adventure.play',
  'audit.read',
  'auth.session.revoke.self',
  'ops.console.read',
  'release.read',
  'world.manage',
  'world.read'
);

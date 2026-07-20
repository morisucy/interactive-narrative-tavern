INSERT INTO "Permission" (
  "id", "code", "name", "module", "description", "createdAt", "updatedAt"
) VALUES (
  'permission-feature-manage', 'feature.manage', '管理账号功能', 'USER',
  '为账号启用或禁用固定产品功能，不授予权限或配额', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
);

INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt") VALUES (
  'role-permission-admin-feature-manage', 'role-admin', 'permission-feature-manage', CURRENT_TIMESTAMP
);

INSERT INTO "RoleTemplatePermission" ("id", "roleTemplateId", "permissionId", "createdAt") VALUES (
  'rtp-admin-feature-manage', 'role-template-administrator', 'permission-feature-manage', CURRENT_TIMESTAMP
);

INSERT INTO "RoleTemplatePermission" ("id", "roleTemplateId", "permissionId", "createdAt")
SELECT 'rtp-support-' || permission."code", 'role-template-support', permission."id", CURRENT_TIMESTAMP
FROM "Permission" permission
WHERE permission."code" IN ('account.support.manage', 'feature.manage')
ON CONFLICT ("roleTemplateId", "permissionId") DO NOTHING;

UPDATE "ClientMenu"
SET "name" = '玩家支持', "path" = '/player-support/accounts', "updatedAt" = CURRENT_TIMESTAMP
WHERE "id" = 'client-menu-admin-accounts';

UPDATE "ClientMenu"
SET "name" = '冒险诊断', "path" = '/player-support/adventures', "updatedAt" = CURRENT_TIMESTAMP
WHERE "id" = 'client-menu-admin-adventures';

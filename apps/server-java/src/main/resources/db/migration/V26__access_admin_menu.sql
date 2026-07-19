-- Access control workspace navigation for the Admin console. Display-only:
-- authorization is enforced by the access.role.assign Permission on the
-- endpoint and the RequirePermission route guard. The requiredPermissionCode
-- reuses the existing Permission so referential integrity holds with no new
-- Permission row.
INSERT INTO "ClientMenu" (
  "id", "clientApplicationId", "code", "name", "path", "icon", "parentId", "menuType",
  "sortNo", "requiredPermissionCode", "createdAt", "updatedAt"
) VALUES (
  'client-menu-admin-access-control', 'client-admin-console', 'access-control', '访问控制',
  '/access-control', 'shield', NULL, 'PAGE', 63, 'access.role.assign',
  CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
)
ON CONFLICT ("clientApplicationId", "code") DO UPDATE SET
  "name" = EXCLUDED."name", "path" = EXCLUDED."path", "icon" = EXCLUDED."icon",
  "sortNo" = EXCLUDED."sortNo", "requiredPermissionCode" = EXCLUDED."requiredPermissionCode",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "RoleMenuGrant" ("id", "roleId", "menuId", "createdAt") VALUES (
  'rmg-admin-client-menu-admin-access-control', 'role-admin',
  'client-menu-admin-access-control', CURRENT_TIMESTAMP
)
ON CONFLICT ("roleId", "menuId") DO NOTHING;

INSERT INTO "RoleTemplateMenuGrant" ("id", "roleTemplateId", "menuId", "createdAt") VALUES (
  'rtmg-admin-client-menu-admin-access-control', 'role-template-administrator',
  'client-menu-admin-access-control', CURRENT_TIMESTAMP
)
ON CONFLICT ("roleTemplateId", "menuId") DO NOTHING;

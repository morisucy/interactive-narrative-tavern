-- Audit workspace navigation for the Admin console. The menu is display-only;
-- authorization is still enforced by the audit.read Permission on the endpoint
-- and the RequirePermission route guard. The requiredPermissionCode ties the
-- menu to the same Permission seeded in V24 so referential integrity holds.
INSERT INTO "ClientMenu" (
  "id", "clientApplicationId", "code", "name", "path", "icon", "parentId", "menuType",
  "sortNo", "requiredPermissionCode", "createdAt", "updatedAt"
) VALUES (
  'client-menu-admin-audit-logs', 'client-admin-console', 'audit-logs', '审计日志',
  '/audit-logs', 'scroll-text', NULL, 'PAGE', 62, 'audit.read',
  CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
)
ON CONFLICT ("clientApplicationId", "code") DO UPDATE SET
  "name" = EXCLUDED."name", "path" = EXCLUDED."path", "icon" = EXCLUDED."icon",
  "sortNo" = EXCLUDED."sortNo", "requiredPermissionCode" = EXCLUDED."requiredPermissionCode",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "RoleMenuGrant" ("id", "roleId", "menuId", "createdAt") VALUES (
  'rmg-admin-client-menu-admin-audit-logs', 'role-admin',
  'client-menu-admin-audit-logs', CURRENT_TIMESTAMP
)
ON CONFLICT ("roleId", "menuId") DO NOTHING;

INSERT INTO "RoleTemplateMenuGrant" ("id", "roleTemplateId", "menuId", "createdAt") VALUES (
  'rtmg-admin-client-menu-admin-audit-logs', 'role-template-administrator',
  'client-menu-admin-audit-logs', CURRENT_TIMESTAMP
)
ON CONFLICT ("roleTemplateId", "menuId") DO NOTHING;

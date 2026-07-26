-- Account Mail Delivery Job diagnostics are read-only operational metadata.
-- ClientMenu controls navigation visibility only; the Admin HTTP endpoint
-- separately enforces job.diagnostics.read.
INSERT INTO "Permission" (
  "id", "code", "name", "module", "description", "createdAt", "updatedAt"
) VALUES (
  'permission-job-diagnostics-read', 'job.diagnostics.read', '查看邮件任务诊断', 'OPS',
  '查看账号邮件持久化任务的队列和终态汇总，不包含受保护载荷',
  CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
)
ON CONFLICT ("code") DO UPDATE SET
  "name" = EXCLUDED."name",
  "module" = EXCLUDED."module",
  "description" = EXCLUDED."description",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
SELECT
  'rp-admin-job-diagnostics-read',
  role."id",
  permission."id",
  CURRENT_TIMESTAMP
FROM "RoleDefinition" role
JOIN "Permission" permission ON permission."code" = 'job.diagnostics.read'
WHERE role."id" = 'role-admin'
ON CONFLICT ("roleId", "permissionId") DO NOTHING;

INSERT INTO "RoleTemplatePermission" (
  "id", "roleTemplateId", "permissionId", "createdAt"
)
SELECT
  'rtp-admin-job-diagnostics-read',
  template."id",
  permission."id",
  CURRENT_TIMESTAMP
FROM "RoleTemplate" template
JOIN "Permission" permission ON permission."code" = 'job.diagnostics.read'
WHERE template."id" = 'role-template-administrator'
ON CONFLICT ("roleTemplateId", "permissionId") DO NOTHING;

INSERT INTO "ClientMenu" (
  "id", "clientApplicationId", "code", "name", "path", "icon", "parentId", "menuType",
  "sortNo", "requiredPermissionCode", "createdAt", "updatedAt"
) VALUES (
  'client-menu-admin-operations', 'client-admin-console', 'operations', '运行诊断',
  '/operations', 'activity', NULL, 'PAGE', 64, 'job.diagnostics.read',
  CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
)
ON CONFLICT ("clientApplicationId", "code") DO UPDATE SET
  "name" = EXCLUDED."name",
  "path" = EXCLUDED."path",
  "icon" = EXCLUDED."icon",
  "parentId" = EXCLUDED."parentId",
  "menuType" = EXCLUDED."menuType",
  "sortNo" = EXCLUDED."sortNo",
  "requiredPermissionCode" = EXCLUDED."requiredPermissionCode",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "RoleMenuGrant" ("id", "roleId", "menuId", "createdAt")
SELECT
  'rmg-admin-' || menu."id",
  role."id",
  menu."id",
  CURRENT_TIMESTAMP
FROM "RoleDefinition" role
JOIN "ClientMenu" menu
  ON menu."clientApplicationId" = 'client-admin-console'
  AND menu."code" = 'operations'
WHERE role."id" = 'role-admin'
ON CONFLICT ("roleId", "menuId") DO NOTHING;

INSERT INTO "RoleTemplateMenuGrant" (
  "id", "roleTemplateId", "menuId", "createdAt"
)
SELECT
  'rtmg-admin-' || menu."id",
  template."id",
  menu."id",
  CURRENT_TIMESTAMP
FROM "RoleTemplate" template
JOIN "ClientMenu" menu
  ON menu."clientApplicationId" = 'client-admin-console'
  AND menu."code" = 'operations'
WHERE template."id" = 'role-template-administrator'
ON CONFLICT ("roleTemplateId", "menuId") DO NOTHING;

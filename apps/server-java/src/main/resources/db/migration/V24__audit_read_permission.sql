-- Content Governance / Player Support audit consumption: a read-only audit
-- query Permission. Sensitive commands already append "AuditLog" rows; this
-- exposes a filtered, paginated read for auditors without any mutation surface.
INSERT INTO "Permission" ("id", "code", "name", "module", "description", "createdAt", "updatedAt") VALUES
  ('permission-audit-read', 'audit.read', '查询审计日志', 'OPS',
   '按操作者、对象、动作和时间范围查询审计记录', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
SELECT 'rp-admin-' || permission."code", 'role-admin', permission."id", CURRENT_TIMESTAMP
FROM "Permission" permission
WHERE permission."code" = 'audit.read';

INSERT INTO "RoleTemplatePermission" ("id", "roleTemplateId", "permissionId", "createdAt")
SELECT 'rtp-admin-' || permission."code", 'role-template-administrator', permission."id", CURRENT_TIMESTAMP
FROM "Permission" permission
WHERE permission."code" = 'audit.read';

-- Player Support account lifecycle: a dedicated, permission-gated command to
-- disable and restore an Account. Disabling revokes active Authentication
-- Sessions and blocks login (User status DISABLED is already rejected by the
-- auth login guard); restoring re-activates. This grants no password access,
-- token issuance, or impersonation.
INSERT INTO "Permission" ("id", "code", "name", "module", "description", "createdAt", "updatedAt") VALUES
  ('permission-account-support-manage', 'account.support.manage', '管理账号支持操作', 'USER',
   '停用与恢复玩家账号并撤销其认证会话', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
SELECT 'rp-admin-' || permission."code", 'role-admin', permission."id", CURRENT_TIMESTAMP
FROM "Permission" permission
WHERE permission."code" = 'account.support.manage';

INSERT INTO "RoleTemplatePermission" ("id", "roleTemplateId", "permissionId", "createdAt")
SELECT 'rtp-admin-' || permission."code", 'role-template-administrator', permission."id", CURRENT_TIMESTAMP
FROM "Permission" permission
WHERE permission."code" = 'account.support.manage';

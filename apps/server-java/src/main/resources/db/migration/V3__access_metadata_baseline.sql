INSERT INTO "Permission" ("id", "code", "name", "module", "description", "createdAt", "updatedAt") VALUES
  ('perm-account-profile-update', 'account.profile.update', '更新个人资料', 'USER', '更新当前账号自己的玩家资料', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-auth-session-revoke-self', 'auth.session.revoke.self', '退出当前认证会话', 'AUTH', '撤销当前账号自己的认证会话', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-quota-usage-read', 'quota.usage.read', '查看个人用量', 'USER', '查看当前账号自己的配额和用量摘要', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT ("code") DO UPDATE SET
  "name" = EXCLUDED."name",
  "module" = EXCLUDED."module",
  "description" = EXCLUDED."description",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
SELECT 'rp-' || LOWER(r."code") || '-' || p."code", r."id", p."id", CURRENT_TIMESTAMP
FROM "RoleDefinition" r
CROSS JOIN "Permission" p
WHERE r."code" IN ('ADMIN', 'TESTER', 'USER')
  AND p."code" IN ('account.profile.update', 'auth.session.revoke.self', 'quota.usage.read')
ON CONFLICT ("roleId", "permissionId") DO NOTHING;

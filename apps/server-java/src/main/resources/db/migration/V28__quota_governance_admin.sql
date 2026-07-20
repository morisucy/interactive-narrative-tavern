INSERT INTO "Permission" (
  "id", "code", "name", "module", "description", "createdAt", "updatedAt"
) VALUES
  ('perm-quota-plan-read', 'quota.plan.read', '查看配额方案治理', 'USER', '查看配额方案修订、限额和发布状态', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-quota-plan-create', 'quota.plan.create', '创建配额方案草稿', 'USER', '为配额方案创建新的不可变修订草稿', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-quota-plan-validate', 'quota.plan.validate', '校验配额方案', 'USER', '校验配额方案草稿及其限额和模型兼容性', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-quota-plan-activate', 'quota.plan.activate', '激活配额方案', 'USER', '首次激活已校验的配额方案修订', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-quota-plan-retire', 'quota.plan.retire', '退役配额方案', 'USER', '退役当前生效的配额方案修订', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-quota-plan-reactivate', 'quota.plan.reactivate', '重新激活配额方案', 'USER', '显式重新激活已退役的配额方案修订', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-quota-assignment-read', 'quota.assignment.read', '查看配额分配', 'USER', '查看账号的当前和历史配额分配', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-quota-assignment-create', 'quota.assignment.create', '创建配额分配', 'USER', '为没有重叠政策的账号创建有生效期的配额分配', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-quota-assignment-migrate', 'quota.assignment.migrate', '迁移配额分配', 'USER', '显式安排账号迁移到新的配额方案修订', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
SELECT 'rp-admin-' || REPLACE(permission."code", '.', '-'), 'role-admin', permission."id", CURRENT_TIMESTAMP
FROM "Permission" permission
WHERE permission."code" IN (
  'quota.plan.read', 'quota.plan.create', 'quota.plan.validate', 'quota.plan.activate',
  'quota.plan.retire', 'quota.plan.reactivate', 'quota.assignment.read',
  'quota.assignment.create', 'quota.assignment.migrate'
);

INSERT INTO "RoleTemplatePermission" ("id", "roleTemplateId", "permissionId", "createdAt")
SELECT 'rtp-admin-' || REPLACE(permission."code", '.', '-'),
  'role-template-administrator', permission."id", CURRENT_TIMESTAMP
FROM "Permission" permission
WHERE permission."code" IN (
  'quota.plan.read', 'quota.plan.create', 'quota.plan.validate', 'quota.plan.activate',
  'quota.plan.retire', 'quota.plan.reactivate', 'quota.assignment.read',
  'quota.assignment.create', 'quota.assignment.migrate'
);

INSERT INTO "ClientMenu" (
  "id", "clientApplicationId", "code", "name", "path", "icon", "parentId", "menuType",
  "sortNo", "requiredPermissionCode", "createdAt", "updatedAt"
) VALUES (
  'client-menu-admin-quota-governance', 'client-admin-console', 'quota-governance',
  '配额方案治理', '/quota-governance', 'sliders-horizontal', NULL, 'PAGE', 36,
  'quota.plan.read', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
);

INSERT INTO "RoleMenuGrant" ("id", "roleId", "menuId", "createdAt")
VALUES (
  'rmg-admin-client-menu-admin-quota-governance', 'role-admin',
  'client-menu-admin-quota-governance', CURRENT_TIMESTAMP
);

INSERT INTO "RoleTemplateMenuGrant" ("id", "roleTemplateId", "menuId", "createdAt")
VALUES (
  'rtmg-admin-client-menu-admin-quota-governance', 'role-template-administrator',
  'client-menu-admin-quota-governance', CURRENT_TIMESTAMP
);

CREATE OR REPLACE FUNCTION "reject_overlapping_quota_assignment"() RETURNS trigger AS $$
BEGIN
  PERFORM pg_advisory_xact_lock(hashtextextended(NEW."userId", 0));
  IF EXISTS (
    SELECT 1
    FROM "QuotaPlanAssignment" assignment
    WHERE assignment."userId" = NEW."userId"
      AND assignment."id" <> NEW."id"
      AND assignment."effectiveFrom" < COALESCE(NEW."effectiveTo", 'infinity'::timestamp)
      AND COALESCE(assignment."effectiveTo", 'infinity'::timestamp) > NEW."effectiveFrom"
  ) THEN
    RAISE EXCEPTION 'quota assignment periods overlap for account %', NEW."userId"
      USING ERRCODE = '23P01';
  END IF;
  RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER "QuotaPlanAssignment_no_overlap"
  BEFORE INSERT OR UPDATE OF "userId", "effectiveFrom", "effectiveTo"
  ON "QuotaPlanAssignment"
  FOR EACH ROW EXECUTE FUNCTION "reject_overlapping_quota_assignment"();

INSERT INTO "Permission" (
  "id", "code", "name", "module", "description", "createdAt", "updatedAt"
) VALUES
  ('perm-generation-config-read', 'generation.config.read', '查看生成治理', 'SYSTEM', '查看模型档位、生成策略和兼容性', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-model-profile-create', 'model-profile.create', '创建模型档位草稿', 'SYSTEM', '创建不可变 Model Profile Revision 草稿', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-model-profile-validate', 'model-profile.validate', '校验模型档位', 'SYSTEM', '校验模型档位能力和部署路由引用', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-model-profile-activate', 'model-profile.activate', '激活模型档位', 'SYSTEM', '首次激活已校验的模型档位版本', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-model-profile-retire', 'model-profile.retire', '退役模型档位', 'SYSTEM', '退役当前生效的模型档位版本', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-model-profile-reactivate', 'model-profile.reactivate', '重新激活模型档位', 'SYSTEM', '显式重新激活已退役的模型档位版本', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-generation-policy-create', 'generation-policy.create', '创建生成策略草稿', 'SYSTEM', '创建不可变 Generation Policy Release 草稿', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-generation-policy-validate', 'generation-policy.validate', '校验生成策略', 'SYSTEM', '校验世界和输出契约兼容性', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-generation-policy-activate', 'generation-policy.activate', '激活生成策略', 'SYSTEM', '首次激活已校验的生成策略版本', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-generation-policy-retire', 'generation-policy.retire', '退役生成策略', 'SYSTEM', '退役当前生效的生成策略版本', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-generation-policy-reactivate', 'generation-policy.reactivate', '重新激活生成策略', 'SYSTEM', '显式重新激活已退役的生成策略版本', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-provider-route-read', 'provider-route.read', '查看模型路由健康', 'SYSTEM', '按部署注册代号查看 Provider Route 运行结果', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-generation-attempt-diagnostics-read', 'generation.attempt.diagnostics.read', '查看生成尝试诊断', 'SYSTEM', '查看无受保护载荷的生成尝试诊断', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
SELECT 'rp-admin-' || REPLACE(permission."code", '.', '-'), 'role-admin', permission."id", CURRENT_TIMESTAMP
FROM "Permission" permission
WHERE permission."code" IN (
  'generation.config.read', 'model-profile.create', 'model-profile.validate',
  'model-profile.activate', 'model-profile.retire', 'model-profile.reactivate',
  'generation-policy.create', 'generation-policy.validate', 'generation-policy.activate',
  'generation-policy.retire', 'generation-policy.reactivate', 'provider-route.read',
  'generation.attempt.diagnostics.read'
);

INSERT INTO "RoleTemplatePermission" ("id", "roleTemplateId", "permissionId", "createdAt")
SELECT 'rtp-admin-' || REPLACE(permission."code", '.', '-'),
  'role-template-administrator', permission."id", CURRENT_TIMESTAMP
FROM "Permission" permission
WHERE permission."code" IN (
  'generation.config.read', 'model-profile.create', 'model-profile.validate',
  'model-profile.activate', 'model-profile.retire', 'model-profile.reactivate',
  'generation-policy.create', 'generation-policy.validate', 'generation-policy.activate',
  'generation-policy.retire', 'generation-policy.reactivate', 'provider-route.read',
  'generation.attempt.diagnostics.read'
);

INSERT INTO "ClientMenu" (
  "id", "clientApplicationId", "code", "name", "path", "icon", "parentId", "menuType",
  "sortNo", "requiredPermissionCode", "createdAt", "updatedAt"
) VALUES (
  'client-menu-admin-generation-governance', 'client-admin-console', 'generation-governance',
  '生成治理', '/generation-governance', 'cpu', NULL, 'PAGE', 55,
  'generation.config.read', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
);

INSERT INTO "RoleMenuGrant" ("id", "roleId", "menuId", "createdAt")
VALUES (
  'rmg-admin-client-menu-admin-generation-governance', 'role-admin',
  'client-menu-admin-generation-governance', CURRENT_TIMESTAMP
);

INSERT INTO "RoleTemplateMenuGrant" ("id", "roleTemplateId", "menuId", "createdAt")
VALUES (
  'rtmg-admin-client-menu-admin-generation-governance', 'role-template-administrator',
  'client-menu-admin-generation-governance', CURRENT_TIMESTAMP
);

CREATE INDEX "GenerationProviderRequest_route_updatedAt_idx"
  ON "GenerationProviderRequest"("providerRouteCode", "updatedAt" DESC);

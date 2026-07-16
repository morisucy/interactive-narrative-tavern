CREATE TYPE "ConfigurationLifecycle" AS ENUM ('DRAFT', 'VALIDATED', 'ACTIVE', 'RETIRED');

CREATE TABLE "World" (
  "id" TEXT NOT NULL,
  "code" TEXT NOT NULL,
  "name" TEXT NOT NULL,
  "official" BOOLEAN NOT NULL DEFAULT false,
  "createdAt" TIMESTAMP(3) NOT NULL,
  "updatedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "World_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "World_code_key" ON "World"("code");

CREATE TABLE "WorldRevision" (
  "id" TEXT NOT NULL,
  "worldId" TEXT NOT NULL,
  "revisionNo" INTEGER NOT NULL,
  "schemaVersion" TEXT NOT NULL,
  "lifecycle" "ConfigurationLifecycle" NOT NULL,
  "contentHash" TEXT NOT NULL,
  "manifestJson" JSONB NOT NULL,
  "validatedAt" TIMESTAMP(3),
  "activatedAt" TIMESTAMP(3),
  "retiredAt" TIMESTAMP(3),
  "createdAt" TIMESTAMP(3) NOT NULL,
  "updatedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "WorldRevision_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "WorldRevision_worldId_fkey" FOREIGN KEY ("worldId") REFERENCES "World"("id") ON DELETE RESTRICT,
  CONSTRAINT "WorldRevision_revisionNo_positive" CHECK ("revisionNo" > 0)
);
CREATE UNIQUE INDEX "WorldRevision_worldId_revisionNo_key" ON "WorldRevision"("worldId", "revisionNo");
CREATE UNIQUE INDEX "WorldRevision_worldId_contentHash_key" ON "WorldRevision"("worldId", "contentHash");
CREATE UNIQUE INDEX "WorldRevision_one_active" ON "WorldRevision"("worldId") WHERE "lifecycle" = 'ACTIVE';

CREATE TABLE "ModelProfile" (
  "id" TEXT NOT NULL,
  "code" TEXT NOT NULL,
  "name" TEXT NOT NULL,
  "createdAt" TIMESTAMP(3) NOT NULL,
  "updatedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "ModelProfile_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "ModelProfile_code_key" ON "ModelProfile"("code");

CREATE TABLE "ModelProfileRevision" (
  "id" TEXT NOT NULL,
  "modelProfileId" TEXT NOT NULL,
  "revisionNo" INTEGER NOT NULL,
  "lifecycle" "ConfigurationLifecycle" NOT NULL,
  "profileKind" TEXT NOT NULL,
  "capabilityTier" TEXT NOT NULL,
  "outputContract" TEXT NOT NULL,
  "providerRouteCodesJson" JSONB NOT NULL,
  "contentHash" TEXT NOT NULL,
  "validatedAt" TIMESTAMP(3),
  "activatedAt" TIMESTAMP(3),
  "retiredAt" TIMESTAMP(3),
  "createdAt" TIMESTAMP(3) NOT NULL,
  "updatedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "ModelProfileRevision_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "ModelProfileRevision_modelProfileId_fkey" FOREIGN KEY ("modelProfileId") REFERENCES "ModelProfile"("id") ON DELETE RESTRICT,
  CONSTRAINT "ModelProfileRevision_revisionNo_positive" CHECK ("revisionNo" > 0),
  CONSTRAINT "ModelProfileRevision_routes_array" CHECK (jsonb_typeof("providerRouteCodesJson") = 'array')
);
CREATE UNIQUE INDEX "ModelProfileRevision_profile_revisionNo_key" ON "ModelProfileRevision"("modelProfileId", "revisionNo");
CREATE UNIQUE INDEX "ModelProfileRevision_profile_contentHash_key" ON "ModelProfileRevision"("modelProfileId", "contentHash");
CREATE UNIQUE INDEX "ModelProfileRevision_one_active" ON "ModelProfileRevision"("modelProfileId") WHERE "lifecycle" = 'ACTIVE';

CREATE TABLE "GenerationPolicy" (
  "id" TEXT NOT NULL,
  "code" TEXT NOT NULL,
  "name" TEXT NOT NULL,
  "createdAt" TIMESTAMP(3) NOT NULL,
  "updatedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "GenerationPolicy_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "GenerationPolicy_code_key" ON "GenerationPolicy"("code");

CREATE TABLE "GenerationPolicyRelease" (
  "id" TEXT NOT NULL,
  "generationPolicyId" TEXT NOT NULL,
  "releaseNo" INTEGER NOT NULL,
  "lifecycle" "ConfigurationLifecycle" NOT NULL,
  "worldSchemaVersion" TEXT NOT NULL,
  "outputContract" TEXT NOT NULL,
  "rulesJson" JSONB NOT NULL,
  "contentHash" TEXT NOT NULL,
  "validatedAt" TIMESTAMP(3),
  "activatedAt" TIMESTAMP(3),
  "retiredAt" TIMESTAMP(3),
  "createdAt" TIMESTAMP(3) NOT NULL,
  "updatedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "GenerationPolicyRelease_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "GenerationPolicyRelease_policyId_fkey" FOREIGN KEY ("generationPolicyId") REFERENCES "GenerationPolicy"("id") ON DELETE RESTRICT,
  CONSTRAINT "GenerationPolicyRelease_releaseNo_positive" CHECK ("releaseNo" > 0)
);
CREATE UNIQUE INDEX "GenerationPolicyRelease_policy_releaseNo_key" ON "GenerationPolicyRelease"("generationPolicyId", "releaseNo");
CREATE UNIQUE INDEX "GenerationPolicyRelease_policy_contentHash_key" ON "GenerationPolicyRelease"("generationPolicyId", "contentHash");
CREATE UNIQUE INDEX "GenerationPolicyRelease_one_active" ON "GenerationPolicyRelease"("generationPolicyId") WHERE "lifecycle" = 'ACTIVE';

CREATE TABLE "QuotaPlanRevision" (
  "id" TEXT NOT NULL,
  "quotaPlanId" TEXT NOT NULL,
  "revisionNo" INTEGER NOT NULL,
  "lifecycle" "ConfigurationLifecycle" NOT NULL,
  "dailyTurnLimit" INTEGER NOT NULL,
  "dailyTokenLimit" INTEGER NOT NULL,
  "maxCharacterCount" INTEGER NOT NULL,
  "maxActiveAdventureCount" INTEGER NOT NULL,
  "canUploadCustomWorld" BOOLEAN NOT NULL,
  "eligibleModelProfileCodesJson" JSONB NOT NULL,
  "contentHash" TEXT NOT NULL,
  "validatedAt" TIMESTAMP(3),
  "activatedAt" TIMESTAMP(3),
  "retiredAt" TIMESTAMP(3),
  "createdAt" TIMESTAMP(3) NOT NULL,
  "updatedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "QuotaPlanRevision_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "QuotaPlanRevision_quotaPlanId_fkey" FOREIGN KEY ("quotaPlanId") REFERENCES "QuotaPlan"("id") ON DELETE RESTRICT,
  CONSTRAINT "QuotaPlanRevision_revisionNo_positive" CHECK ("revisionNo" > 0),
  CONSTRAINT "QuotaPlanRevision_model_profiles_array" CHECK (jsonb_typeof("eligibleModelProfileCodesJson") = 'array')
);
CREATE UNIQUE INDEX "QuotaPlanRevision_plan_revisionNo_key" ON "QuotaPlanRevision"("quotaPlanId", "revisionNo");
CREATE UNIQUE INDEX "QuotaPlanRevision_plan_contentHash_key" ON "QuotaPlanRevision"("quotaPlanId", "contentHash");
CREATE UNIQUE INDEX "QuotaPlanRevision_one_active" ON "QuotaPlanRevision"("quotaPlanId") WHERE "lifecycle" = 'ACTIVE';

CREATE OR REPLACE FUNCTION "reject_published_revision_edit"() RETURNS trigger AS $$
BEGIN
  IF OLD."lifecycle" IN ('ACTIVE', 'RETIRED')
    AND (to_jsonb(NEW) - ARRAY['lifecycle', 'activatedAt', 'retiredAt', 'updatedAt'])
      IS DISTINCT FROM (to_jsonb(OLD) - ARRAY['lifecycle', 'activatedAt', 'retiredAt', 'updatedAt']) THEN
    RAISE EXCEPTION 'published configuration revisions are immutable';
  END IF;
  RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER "WorldRevision_immutable" BEFORE UPDATE ON "WorldRevision"
  FOR EACH ROW EXECUTE FUNCTION "reject_published_revision_edit"();
CREATE TRIGGER "ModelProfileRevision_immutable" BEFORE UPDATE ON "ModelProfileRevision"
  FOR EACH ROW EXECUTE FUNCTION "reject_published_revision_edit"();
CREATE TRIGGER "GenerationPolicyRelease_immutable" BEFORE UPDATE ON "GenerationPolicyRelease"
  FOR EACH ROW EXECUTE FUNCTION "reject_published_revision_edit"();
CREATE TRIGGER "QuotaPlanRevision_immutable" BEFORE UPDATE ON "QuotaPlanRevision"
  FOR EACH ROW EXECUTE FUNCTION "reject_published_revision_edit"();

INSERT INTO "ModelProfile" ("id", "code", "name", "createdAt", "updatedAt") VALUES
  ('model-profile-standard-local', 'STANDARD_LOCAL', '标准本地模型', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO "ModelProfileRevision" (
  "id", "modelProfileId", "revisionNo", "lifecycle", "profileKind", "capabilityTier",
  "outputContract", "providerRouteCodesJson", "contentHash", "validatedAt", "activatedAt", "createdAt", "updatedAt"
) VALUES (
  'model-profile-standard-local-r1', 'model-profile-standard-local', 1, 'DRAFT', 'DEPLOYMENT_REGISTERED',
  'STANDARD', 'narrative-json-v1', '["local-primary"]'::jsonb,
  'sha256:standard-local-r1', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
);

INSERT INTO "GenerationPolicy" ("id", "code", "name", "createdAt", "updatedAt") VALUES
  ('generation-policy-baseline', 'BASELINE', '基础生成策略', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO "GenerationPolicyRelease" (
  "id", "generationPolicyId", "releaseNo", "lifecycle", "worldSchemaVersion", "outputContract",
  "rulesJson", "contentHash", "validatedAt", "activatedAt", "createdAt", "updatedAt"
) VALUES (
  'generation-policy-baseline-r1', 'generation-policy-baseline', 1, 'DRAFT', 'intavern.world.v1',
  'narrative-json-v1', '{"maxProviderRequests":2,"requiresStructuredOutput":true}'::jsonb,
  'sha256:generation-policy-baseline-r1', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
);

INSERT INTO "QuotaPlanRevision" (
  "id", "quotaPlanId", "revisionNo", "lifecycle", "dailyTurnLimit", "dailyTokenLimit",
  "maxCharacterCount", "maxActiveAdventureCount", "canUploadCustomWorld",
  "eligibleModelProfileCodesJson", "contentHash", "validatedAt", "activatedAt", "createdAt", "updatedAt"
)
SELECT
  q."id" || '-r1', q."id", 1, 'DRAFT', q."dailyTurnLimit", q."dailyTokenLimit",
  q."maxCharacterCount", q."maxActiveSessionCount", q."canUploadCustomWorld",
  CASE WHEN q."canUsePremiumModels" THEN '["STANDARD_LOCAL"]'::jsonb ELSE '["STANDARD_LOCAL"]'::jsonb END,
  'sha256:' || lower(q."code") || '-r1', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM "QuotaPlan" q;

INSERT INTO "Permission" ("id", "code", "name", "module", "description", "createdAt", "updatedAt") VALUES
  ('perm-reference-config-read', 'reference.config.read', '查看版本化配置', 'SYSTEM', '读取版本化产品配置及其发布状态', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-reference-config-validate', 'reference.config.validate', '校验版本化配置', 'SYSTEM', '校验草稿配置修订', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-reference-config-activate', 'reference.config.activate', '激活版本化配置', 'SYSTEM', '激活已校验或已退役配置修订', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-reference-config-retire', 'reference.config.retire', '退役版本化配置', 'SYSTEM', '退役当前生效配置修订', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-test-console-read', 'test-console.read', '查看测试控制台', 'SYSTEM', '查看当前测试场景及其到期状态', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('perm-test-console-manage', 'test-console.manage', '管理测试场景', 'SYSTEM', '启停预定义且自动到期的测试场景', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
SELECT 'rp-admin-' || p."code", 'role-admin', p."id", CURRENT_TIMESTAMP
FROM "Permission" p
WHERE p."code" IN (
  'reference.config.read', 'reference.config.validate', 'reference.config.activate',
  'reference.config.retire', 'test-console.read', 'test-console.manage'
);

INSERT INTO "RoleTemplatePermission" ("id", "roleTemplateId", "permissionId", "createdAt")
SELECT 'rtp-admin-' || p."code", 'role-template-administrator', p."id", CURRENT_TIMESTAMP
FROM "Permission" p
WHERE p."code" IN (
  'reference.config.read', 'reference.config.validate', 'reference.config.activate',
  'reference.config.retire', 'test-console.read', 'test-console.manage'
);

INSERT INTO "ClientMenu" (
  "id", "clientApplicationId", "code", "name", "path", "icon", "parentId", "menuType",
  "sortNo", "requiredPermissionCode", "createdAt", "updatedAt"
) VALUES (
  'client-menu-admin-reference-data', 'client-admin-console', 'reference-data', '版本化配置',
  '/reference-data', 'layers-3', NULL, 'PAGE', 50, 'reference.config.read', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
), (
  'client-menu-admin-test-console', 'client-admin-console', 'test-console', '测试控制台',
  '/test-console', 'flask-conical', NULL, 'PAGE', 90, 'test-console.read', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
);

INSERT INTO "RoleMenuGrant" ("id", "roleId", "menuId", "createdAt") VALUES
  ('rmg-admin-client-menu-admin-reference-data', 'role-admin', 'client-menu-admin-reference-data', CURRENT_TIMESTAMP),
  ('rmg-admin-client-menu-admin-test-console', 'role-admin', 'client-menu-admin-test-console', CURRENT_TIMESTAMP);

INSERT INTO "RoleTemplateMenuGrant" ("id", "roleTemplateId", "menuId", "createdAt") VALUES
  ('rtmg-admin-client-menu-admin-reference-data', 'role-template-administrator', 'client-menu-admin-reference-data', CURRENT_TIMESTAMP),
  ('rtmg-admin-client-menu-admin-test-console', 'role-template-administrator', 'client-menu-admin-test-console', CURRENT_TIMESTAMP);

CREATE TYPE "WorldSafetyStatus" AS ENUM ('PENDING', 'PASSED', 'BLOCKED');

ALTER TABLE "World" ADD COLUMN "ownerAccountId" TEXT;
ALTER TABLE "World" ADD COLUMN "visibility" "WorldVisibility" NOT NULL DEFAULT 'OFFICIAL';
-- Pre-cutover Worlds have no ownership metadata and remain official reference data.
UPDATE "World" SET "official" = true, "visibility" = 'OFFICIAL'
WHERE "official" = false AND "ownerAccountId" IS NULL;
ALTER TABLE "World" ADD CONSTRAINT "World_ownerAccountId_fkey"
  FOREIGN KEY ("ownerAccountId") REFERENCES "User"("id") ON DELETE RESTRICT;
ALTER TABLE "World" ADD CONSTRAINT "World_ownership_consistent" CHECK (
  ("official" = true AND "ownerAccountId" IS NULL AND "visibility" = 'OFFICIAL')
  OR ("official" = false AND "ownerAccountId" IS NOT NULL AND "visibility" IN ('PRIVATE', 'UNLISTED', 'PUBLIC'))
);
CREATE INDEX "World_owner_visibility_idx" ON "World"("ownerAccountId", "visibility", "updatedAt");

ALTER TABLE "CustomWorldUpload" ADD COLUMN "sourceAssetId" TEXT;
ALTER TABLE "CustomWorldUpload" ADD COLUMN "worldId" TEXT;
ALTER TABLE "CustomWorldUpload" ADD COLUMN "worldRevisionId" TEXT;
ALTER TABLE "CustomWorldUpload" ADD COLUMN "contentHash" TEXT;
ALTER TABLE "CustomWorldUpload" ADD CONSTRAINT "CustomWorldUpload_sourceAssetId_fkey"
  FOREIGN KEY ("sourceAssetId") REFERENCES "AssetObject"("id") ON DELETE RESTRICT;
ALTER TABLE "CustomWorldUpload" ADD CONSTRAINT "CustomWorldUpload_worldId_fkey"
  FOREIGN KEY ("worldId") REFERENCES "World"("id") ON DELETE RESTRICT;
ALTER TABLE "CustomWorldUpload" ADD CONSTRAINT "CustomWorldUpload_worldRevisionId_fkey"
  FOREIGN KEY ("worldRevisionId") REFERENCES "WorldRevision"("id") ON DELETE RESTRICT;
CREATE UNIQUE INDEX "CustomWorldUpload_sourceAssetId_key"
  ON "CustomWorldUpload"("sourceAssetId") WHERE "sourceAssetId" IS NOT NULL;

CREATE TABLE "WorldRevisionSafetyAssessment" (
  "worldRevisionId" TEXT NOT NULL,
  "status" "WorldSafetyStatus" NOT NULL,
  "reasonCodesJson" JSONB NOT NULL,
  "assessorVersion" TEXT NOT NULL,
  "assessedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "WorldRevisionSafetyAssessment_pkey" PRIMARY KEY ("worldRevisionId"),
  CONSTRAINT "WorldRevisionSafetyAssessment_revision_fkey"
    FOREIGN KEY ("worldRevisionId") REFERENCES "WorldRevision"("id") ON DELETE RESTRICT,
  CONSTRAINT "WorldRevisionSafetyAssessment_reasons_array"
    CHECK (jsonb_typeof("reasonCodesJson") = 'array')
);

INSERT INTO "Permission" ("id", "code", "name", "module", "description", "createdAt", "updatedAt")
VALUES (
  'permission-world-private-manage', 'world.private.manage', '管理私有世界',
  'WORLD', '创建、查看和修订本人拥有的私有世界', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
)
ON CONFLICT ("code") DO UPDATE SET
  "name" = EXCLUDED."name",
  "description" = EXCLUDED."description",
  "module" = EXCLUDED."module",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
SELECT 'rp-user-world-private-manage', 'role-user', permission."id", CURRENT_TIMESTAMP
FROM "Permission" permission
WHERE permission."code" = 'world.private.manage'
ON CONFLICT ("roleId", "permissionId") DO NOTHING;

INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
SELECT 'rp-' || role."code" || '-world-private-manage', role."id", permission."id", CURRENT_TIMESTAMP
FROM "RoleDefinition" role
JOIN "Permission" permission ON permission."code" = 'world.private.manage'
WHERE role."code" IN ('ADMIN', 'TESTER')
ON CONFLICT ("roleId", "permissionId") DO NOTHING;

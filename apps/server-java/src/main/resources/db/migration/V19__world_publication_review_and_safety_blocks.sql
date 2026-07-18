CREATE TABLE "WorldPublicationReview" (
  "id" TEXT NOT NULL,
  "worldRevisionId" TEXT NOT NULL,
  "attemptNo" INTEGER NOT NULL,
  "status" TEXT NOT NULL,
  "version" INTEGER NOT NULL DEFAULT 0,
  "submittedByAccountId" TEXT,
  "reviewedByAccountId" TEXT,
  "decisionReason" TEXT,
  "evidenceJson" JSONB NOT NULL DEFAULT '[]'::jsonb,
  "submittedAt" TIMESTAMP(3) NOT NULL,
  "decidedAt" TIMESTAMP(3),
  "updatedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "WorldPublicationReview_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "WorldPublicationReview_revision_fkey" FOREIGN KEY ("worldRevisionId")
    REFERENCES "WorldRevision"("id") ON DELETE RESTRICT,
  CONSTRAINT "WorldPublicationReview_submitter_fkey" FOREIGN KEY ("submittedByAccountId")
    REFERENCES "User"("id") ON DELETE RESTRICT,
  CONSTRAINT "WorldPublicationReview_reviewer_fkey" FOREIGN KEY ("reviewedByAccountId")
    REFERENCES "User"("id") ON DELETE RESTRICT,
  CONSTRAINT "WorldPublicationReview_attempt_positive" CHECK ("attemptNo" > 0),
  CONSTRAINT "WorldPublicationReview_version_nonnegative" CHECK ("version" >= 0),
  CONSTRAINT "WorldPublicationReview_status_check"
    CHECK ("status" IN ('SUBMITTED', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
  CONSTRAINT "WorldPublicationReview_evidence_array" CHECK (jsonb_typeof("evidenceJson") = 'array')
);
CREATE UNIQUE INDEX "WorldPublicationReview_revision_attempt_key"
  ON "WorldPublicationReview"("worldRevisionId", "attemptNo");
CREATE UNIQUE INDEX "WorldPublicationReview_one_submitted"
  ON "WorldPublicationReview"("worldRevisionId") WHERE "status" = 'SUBMITTED';
CREATE INDEX "WorldPublicationReview_queue_idx"
  ON "WorldPublicationReview"("status", "submittedAt", "id");

CREATE TABLE "WorldSafetyBlockEvent" (
  "id" TEXT NOT NULL,
  "worldRevisionId" TEXT NOT NULL,
  "eventNo" INTEGER NOT NULL,
  "action" TEXT NOT NULL,
  "reasonCode" TEXT NOT NULL,
  "reason" TEXT NOT NULL,
  "evidenceJson" JSONB NOT NULL DEFAULT '[]'::jsonb,
  "operatorAccountId" TEXT NOT NULL,
  "requestId" TEXT NOT NULL,
  "createdAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "WorldSafetyBlockEvent_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "WorldSafetyBlockEvent_revision_fkey" FOREIGN KEY ("worldRevisionId")
    REFERENCES "WorldRevision"("id") ON DELETE RESTRICT,
  CONSTRAINT "WorldSafetyBlockEvent_operator_fkey" FOREIGN KEY ("operatorAccountId")
    REFERENCES "User"("id") ON DELETE RESTRICT,
  CONSTRAINT "WorldSafetyBlockEvent_event_positive" CHECK ("eventNo" > 0),
  CONSTRAINT "WorldSafetyBlockEvent_action_check" CHECK ("action" IN ('BLOCK', 'CLEAR')),
  CONSTRAINT "WorldSafetyBlockEvent_evidence_array" CHECK (jsonb_typeof("evidenceJson") = 'array')
);
CREATE UNIQUE INDEX "WorldSafetyBlockEvent_revision_event_key"
  ON "WorldSafetyBlockEvent"("worldRevisionId", "eventNo");
CREATE INDEX "WorldSafetyBlockEvent_revision_created_idx"
  ON "WorldSafetyBlockEvent"("worldRevisionId", "createdAt" DESC, "eventNo" DESC);

CREATE OR REPLACE FUNCTION "world_revision_is_blocked"(revision_id TEXT) RETURNS BOOLEAN AS $$
  SELECT COALESCE((
    SELECT event."action" = 'BLOCK'
    FROM "WorldSafetyBlockEvent" event
    WHERE event."worldRevisionId" = revision_id
    ORDER BY event."eventNo" DESC
    LIMIT 1
  ), false);
$$ LANGUAGE sql STABLE;

INSERT INTO "WorldRevisionSafetyAssessment" (
  "worldRevisionId", "status", "reasonCodesJson", "assessorVersion", "assessedAt"
)
SELECT revision."id", 'PASSED', '[]'::jsonb, 'official-import-v1', CURRENT_TIMESTAMP
FROM "WorldRevision" revision
JOIN "World" world ON world."id" = revision."worldId"
WHERE world."official" = true
ON CONFLICT ("worldRevisionId") DO NOTHING;

INSERT INTO "WorldPublicationReview" (
  "id", "worldRevisionId", "attemptNo", "status", "version", "submittedByAccountId",
  "reviewedByAccountId", "decisionReason", "evidenceJson", "submittedAt", "decidedAt", "updatedAt"
)
SELECT 'official-review-' || revision."id", revision."id", 1, 'APPROVED', 1, NULL, NULL,
  'VERSION_CONTROLLED_OFFICIAL_IMPORT', '["git-manifest"]'::jsonb,
  revision."createdAt", CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM "WorldRevision" revision
JOIN "World" world ON world."id" = revision."worldId"
WHERE world."official" = true
ON CONFLICT ("worldRevisionId", "attemptNo") DO NOTHING;

INSERT INTO "Permission" ("id", "code", "name", "module", "description", "createdAt", "updatedAt") VALUES
  ('permission-world-review-manage', 'world.review.manage', '管理世界发布审核', 'WORLD',
   '审核私有或官方 World Revision 的公共目录资格', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('permission-world-safety-block', 'world.safety.block', '管理世界安全阻断', 'WORLD',
   '立即阻断或解除 World Revision 的新处理与使用', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT ("code") DO UPDATE SET
  "name" = EXCLUDED."name", "description" = EXCLUDED."description",
  "module" = EXCLUDED."module", "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
SELECT 'rp-admin-' || permission."code", 'role-admin', permission."id", CURRENT_TIMESTAMP
FROM "Permission" permission
WHERE permission."code" IN ('world.review.manage', 'world.safety.block')
ON CONFLICT ("roleId", "permissionId") DO NOTHING;

INSERT INTO "RoleTemplatePermission" ("id", "roleTemplateId", "permissionId", "createdAt")
SELECT 'rtp-admin-' || permission."code", 'role-template-administrator', permission."id", CURRENT_TIMESTAMP
FROM "Permission" permission
WHERE permission."code" IN ('world.review.manage', 'world.safety.block')
ON CONFLICT ("roleTemplateId", "permissionId") DO NOTHING;

INSERT INTO "ClientMenu" (
  "id", "clientApplicationId", "code", "name", "path", "icon", "parentId", "menuType",
  "sortNo", "requiredPermissionCode", "createdAt", "updatedAt"
) VALUES (
  'client-menu-admin-content-governance', 'client-admin-console', 'content-governance', '内容治理',
  '/content-governance', 'shield-check', NULL, 'PAGE', 60, 'world.review.manage',
  CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
)
ON CONFLICT ("clientApplicationId", "code") DO UPDATE SET
  "name" = EXCLUDED."name", "path" = EXCLUDED."path", "icon" = EXCLUDED."icon",
  "sortNo" = EXCLUDED."sortNo", "requiredPermissionCode" = EXCLUDED."requiredPermissionCode",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "ClientMenu" (
  "id", "clientApplicationId", "code", "name", "path", "icon", "parentId", "menuType",
  "sortNo", "requiredPermissionCode", "createdAt", "updatedAt"
) VALUES (
  'client-menu-admin-content-safety', 'client-admin-console', 'content-governance-safety', '内容安全',
  '/content-governance', 'shield-alert', NULL, 'PAGE', 61, 'world.safety.block',
  CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
)
ON CONFLICT ("clientApplicationId", "code") DO UPDATE SET
  "name" = EXCLUDED."name", "path" = EXCLUDED."path", "icon" = EXCLUDED."icon",
  "sortNo" = EXCLUDED."sortNo", "requiredPermissionCode" = EXCLUDED."requiredPermissionCode",
  "updatedAt" = CURRENT_TIMESTAMP;

INSERT INTO "RoleMenuGrant" ("id", "roleId", "menuId", "createdAt") VALUES (
  'rmg-admin-client-menu-admin-content-governance', 'role-admin',
  'client-menu-admin-content-governance', CURRENT_TIMESTAMP
)
ON CONFLICT ("roleId", "menuId") DO NOTHING;

INSERT INTO "RoleMenuGrant" ("id", "roleId", "menuId", "createdAt") VALUES (
  'rmg-admin-client-menu-admin-content-safety', 'role-admin',
  'client-menu-admin-content-safety', CURRENT_TIMESTAMP
)
ON CONFLICT ("roleId", "menuId") DO NOTHING;

INSERT INTO "RoleTemplateMenuGrant" ("id", "roleTemplateId", "menuId", "createdAt") VALUES
  (
    'rtmg-admin-client-menu-admin-content-governance', 'role-template-administrator',
    'client-menu-admin-content-governance', CURRENT_TIMESTAMP
  ),
  (
    'rtmg-admin-client-menu-admin-content-safety', 'role-template-administrator',
    'client-menu-admin-content-safety', CURRENT_TIMESTAMP
  )
ON CONFLICT ("roleTemplateId", "menuId") DO NOTHING;

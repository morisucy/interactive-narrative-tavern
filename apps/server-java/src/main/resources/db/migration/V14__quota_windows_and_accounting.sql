ALTER TABLE "QuotaPlanAssignment" ADD COLUMN "quotaPlanRevisionId" TEXT;

UPDATE "QuotaPlanAssignment" assignment
SET "quotaPlanRevisionId" = (
  SELECT candidate."id"
  FROM "QuotaPlanRevision" candidate
  WHERE candidate."quotaPlanId" = assignment."quotaPlanId"
  ORDER BY
    CASE candidate."lifecycle" WHEN 'ACTIVE' THEN 0 WHEN 'RETIRED' THEN 1 ELSE 2 END,
    candidate."revisionNo" DESC
  LIMIT 1
);

ALTER TABLE "QuotaPlanAssignment" ALTER COLUMN "quotaPlanRevisionId" SET NOT NULL;
ALTER TABLE "QuotaPlanAssignment" ADD CONSTRAINT "QuotaPlanAssignment_quotaPlanRevisionId_fkey"
  FOREIGN KEY ("quotaPlanRevisionId") REFERENCES "QuotaPlanRevision"("id") ON DELETE RESTRICT;
CREATE INDEX "QuotaPlanAssignment_revision_idx" ON "QuotaPlanAssignment"("quotaPlanRevisionId");

ALTER TABLE "ModelProfileRevision"
  ADD COLUMN "maxTokensPerAttempt" INTEGER NOT NULL DEFAULT 4096;
ALTER TABLE "ModelProfileRevision" ADD CONSTRAINT "ModelProfileRevision_maxTokensPerAttempt_positive"
  CHECK ("maxTokensPerAttempt" > 0);

CREATE TABLE "QuotaPlanLimit" (
  "id" TEXT NOT NULL,
  "quotaPlanRevisionId" TEXT NOT NULL,
  "metric" TEXT NOT NULL,
  "windowUnit" TEXT NOT NULL,
  "windowSize" INTEGER NOT NULL DEFAULT 1,
  "limitAmount" BIGINT NOT NULL,
  "createdAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "QuotaPlanLimit_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "QuotaPlanLimit_revision_fkey" FOREIGN KEY ("quotaPlanRevisionId")
    REFERENCES "QuotaPlanRevision"("id") ON DELETE RESTRICT,
  CONSTRAINT "QuotaPlanLimit_metric_check" CHECK (
    "metric" IN ('GENERATION_COUNT', 'TOKEN_COUNT', 'CONCURRENT_ATTEMPTS')
  ),
  CONSTRAINT "QuotaPlanLimit_window_check" CHECK ("windowUnit" IN ('DAY', 'WEEK', 'CONCURRENT')),
  CONSTRAINT "QuotaPlanLimit_window_size_positive" CHECK ("windowSize" > 0),
  CONSTRAINT "QuotaPlanLimit_amount_nonnegative" CHECK ("limitAmount" >= 0),
  CONSTRAINT "QuotaPlanLimit_concurrent_shape" CHECK (
    ("metric" = 'CONCURRENT_ATTEMPTS' AND "windowUnit" = 'CONCURRENT')
    OR ("metric" <> 'CONCURRENT_ATTEMPTS' AND "windowUnit" <> 'CONCURRENT')
  )
);
CREATE UNIQUE INDEX "QuotaPlanLimit_revision_metric_window_key"
  ON "QuotaPlanLimit"("quotaPlanRevisionId", "metric", "windowUnit", "windowSize");

INSERT INTO "QuotaPlanLimit" (
  "id", "quotaPlanRevisionId", "metric", "windowUnit", "windowSize", "limitAmount", "createdAt"
)
SELECT revision."id" || '-generation-day', revision."id", 'GENERATION_COUNT', 'DAY', 1,
  revision."dailyTurnLimit", CURRENT_TIMESTAMP
FROM "QuotaPlanRevision" revision
UNION ALL
SELECT revision."id" || '-token-day', revision."id", 'TOKEN_COUNT', 'DAY', 1,
  revision."dailyTokenLimit", CURRENT_TIMESTAMP
FROM "QuotaPlanRevision" revision
UNION ALL
SELECT revision."id" || '-concurrent', revision."id", 'CONCURRENT_ATTEMPTS', 'CONCURRENT', 1,
  CASE root."code" WHEN 'FREE' THEN 1 WHEN 'TESTER_FULL' THEN 4 ELSE 20 END, CURRENT_TIMESTAMP
FROM "QuotaPlanRevision" revision
JOIN "QuotaPlan" root ON root."id" = revision."quotaPlanId";

CREATE OR REPLACE FUNCTION "reject_published_quota_limit_edit"() RETURNS trigger AS $$
DECLARE
  revision_id TEXT;
  revision_lifecycle "ConfigurationLifecycle";
BEGIN
  revision_id := COALESCE(NEW."quotaPlanRevisionId", OLD."quotaPlanRevisionId");
  SELECT "lifecycle" INTO revision_lifecycle FROM "QuotaPlanRevision" WHERE "id" = revision_id;
  IF revision_lifecycle IN ('ACTIVE', 'RETIRED') THEN
    RAISE EXCEPTION 'published quota plan limits are immutable';
  END IF;
  RETURN COALESCE(NEW, OLD);
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER "QuotaPlanLimit_published_immutable"
  BEFORE INSERT OR UPDATE OR DELETE ON "QuotaPlanLimit"
  FOR EACH ROW EXECUTE FUNCTION "reject_published_quota_limit_edit"();

ALTER TABLE "QuotaReservation" ADD COLUMN "expiresAt" TIMESTAMP(3);
UPDATE "QuotaReservation"
SET "expiresAt" = CASE
  WHEN "status" = 'RESERVED' THEN "createdAt" + INTERVAL '10 minutes'
  ELSE COALESCE("settledAt", "releasedAt", "updatedAt")
END;
ALTER TABLE "QuotaReservation" ALTER COLUMN "expiresAt" SET NOT NULL;
CREATE INDEX "QuotaReservation_expiry_idx" ON "QuotaReservation"("status", "expiresAt");

CREATE TABLE "QuotaAdjustment" (
  "id" TEXT NOT NULL,
  "accountId" TEXT NOT NULL,
  "metric" TEXT NOT NULL,
  "amount" BIGINT NOT NULL,
  "reason" TEXT NOT NULL,
  "relatedAttemptId" TEXT,
  "effectiveFrom" TIMESTAMP(3) NOT NULL,
  "effectiveTo" TIMESTAMP(3),
  "actorAccountId" TEXT NOT NULL,
  "createdAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "QuotaAdjustment_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "QuotaAdjustment_account_fkey" FOREIGN KEY ("accountId")
    REFERENCES "User"("id") ON DELETE RESTRICT,
  CONSTRAINT "QuotaAdjustment_attempt_fkey" FOREIGN KEY ("relatedAttemptId")
    REFERENCES "GenerationAttempt"("id") ON DELETE RESTRICT,
  CONSTRAINT "QuotaAdjustment_actor_fkey" FOREIGN KEY ("actorAccountId")
    REFERENCES "User"("id") ON DELETE RESTRICT,
  CONSTRAINT "QuotaAdjustment_metric_check" CHECK (
    "metric" IN ('GENERATION_COUNT', 'TOKEN_COUNT', 'CONCURRENT_ATTEMPTS')
  ),
  CONSTRAINT "QuotaAdjustment_amount_nonzero" CHECK ("amount" <> 0),
  CONSTRAINT "QuotaAdjustment_reason_present" CHECK (length(trim("reason")) BETWEEN 1 AND 500),
  CONSTRAINT "QuotaAdjustment_period_valid" CHECK (
    "effectiveTo" IS NULL OR "effectiveTo" > "effectiveFrom"
  )
);
CREATE INDEX "QuotaAdjustment_account_metric_period_idx"
  ON "QuotaAdjustment"("accountId", "metric", "effectiveFrom", "effectiveTo");

CREATE OR REPLACE FUNCTION "reject_quota_adjustment_mutation"() RETURNS trigger AS $$
BEGIN
  RAISE EXCEPTION 'quota adjustments are append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER "QuotaAdjustment_append_only"
  BEFORE UPDATE OR DELETE ON "QuotaAdjustment"
  FOR EACH ROW EXECUTE FUNCTION "reject_quota_adjustment_mutation"();

INSERT INTO "Permission" (
  "id", "code", "name", "module", "description", "createdAt", "updatedAt"
) VALUES (
  'perm-quota-adjustment-create', 'quota.adjustment.create', '追加配额修正', 'USER',
  '为账号追加有原因和有效期的配额修正，不修改原始 Usage', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
);

INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
VALUES ('rp-admin-quota-adjustment-create', 'role-admin', 'perm-quota-adjustment-create', CURRENT_TIMESTAMP);

INSERT INTO "RoleTemplatePermission" ("id", "roleTemplateId", "permissionId", "createdAt")
VALUES (
  'rtp-admin-quota-adjustment-create', 'role-template-administrator',
  'perm-quota-adjustment-create', CURRENT_TIMESTAMP
);

INSERT INTO "ClientMenu" (
  "id", "clientApplicationId", "code", "name", "path", "icon", "parentId", "menuType",
  "sortNo", "requiredPermissionCode", "createdAt", "updatedAt"
) VALUES (
  'client-menu-admin-quota', 'client-admin-console', 'quota', '配额与用量', '/quota',
  'gauge', NULL, 'PAGE', 35, 'account.read', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
);

INSERT INTO "RoleMenuGrant" ("id", "roleId", "menuId", "createdAt")
VALUES ('rmg-admin-client-menu-admin-quota', 'role-admin', 'client-menu-admin-quota', CURRENT_TIMESTAMP);

INSERT INTO "RoleTemplateMenuGrant" ("id", "roleTemplateId", "menuId", "createdAt")
VALUES (
  'rtmg-admin-client-menu-admin-quota', 'role-template-administrator',
  'client-menu-admin-quota', CURRENT_TIMESTAMP
);

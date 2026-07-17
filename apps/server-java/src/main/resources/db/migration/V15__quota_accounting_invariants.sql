CREATE OR REPLACE FUNCTION "reject_quota_usage_mutation"() RETURNS trigger AS $$
BEGIN
  RAISE EXCEPTION 'quota usage is immutable';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER "QuotaUsage_immutable"
  BEFORE UPDATE OR DELETE ON "QuotaUsage"
  FOR EACH ROW EXECUTE FUNCTION "reject_quota_usage_mutation"();

ALTER TABLE "QuotaPlanLimit" DISABLE TRIGGER "QuotaPlanLimit_published_immutable";

INSERT INTO "QuotaPlanLimit" (
  "id", "quotaPlanRevisionId", "metric", "windowUnit", "windowSize", "limitAmount", "createdAt"
)
SELECT revision."id" || '-generation-week', revision."id", 'GENERATION_COUNT', 'WEEK', 1,
  revision."dailyTurnLimit"::bigint * 7, CURRENT_TIMESTAMP
FROM "QuotaPlanRevision" revision
UNION ALL
SELECT revision."id" || '-token-week', revision."id", 'TOKEN_COUNT', 'WEEK', 1,
  revision."dailyTokenLimit"::bigint * 7, CURRENT_TIMESTAMP
FROM "QuotaPlanRevision" revision;

ALTER TABLE "QuotaPlanLimit" ENABLE TRIGGER "QuotaPlanLimit_published_immutable";

ALTER TABLE "QuotaPlanRevision"
  ADD CONSTRAINT "QuotaPlanRevision_id_plan_key" UNIQUE ("id", "quotaPlanId");

ALTER TABLE "QuotaPlanAssignment"
  ADD CONSTRAINT "QuotaPlanAssignment_plan_revision_fkey"
  FOREIGN KEY ("quotaPlanRevisionId", "quotaPlanId")
  REFERENCES "QuotaPlanRevision"("id", "quotaPlanId") ON DELETE RESTRICT;

-- Keep the historical V4 migration immutable while allowing a legacy baseline
-- that already had this column to reach the current Java schema.
ALTER TABLE "AuthSession"
  ADD COLUMN IF NOT EXISTS "accessTokenExpiresAt" TIMESTAMP(3);

UPDATE "AuthSession"
SET "accessTokenExpiresAt" = LEAST("expiresAt", "lastActiveAt" + INTERVAL '1 day')
WHERE "accessTokenExpiresAt" IS NULL;

ALTER TABLE "AuthSession"
  ALTER COLUMN "accessTokenExpiresAt" SET NOT NULL;

CREATE INDEX IF NOT EXISTS "AuthSession_userId_status_accessTokenExpiresAt_idx"
  ON "AuthSession"("userId", "status", "accessTokenExpiresAt");

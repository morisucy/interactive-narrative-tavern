ALTER TABLE "AuthSession"
  ADD COLUMN "accessTokenExpiresAt" TIMESTAMP(3);

UPDATE "AuthSession"
SET "accessTokenExpiresAt" = LEAST("expiresAt", "lastActiveAt" + INTERVAL '1 day')
WHERE "accessTokenExpiresAt" IS NULL;

ALTER TABLE "AuthSession"
  ALTER COLUMN "accessTokenExpiresAt" SET NOT NULL;

CREATE INDEX "AuthSession_userId_status_accessTokenExpiresAt_idx"
  ON "AuthSession"("userId", "status", "accessTokenExpiresAt");

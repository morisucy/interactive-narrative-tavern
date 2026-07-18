BEGIN;

CREATE TABLE IF NOT EXISTS "MigrationQuarantine" (
  "id" TEXT NOT NULL,
  "runId" TEXT NOT NULL,
  "sourceTable" TEXT NOT NULL,
  "sourceId" TEXT NOT NULL,
  "reason" TEXT NOT NULL,
  "payloadJson" JSONB,
  "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "MigrationQuarantine_pkey" PRIMARY KEY ("id")
);

INSERT INTO "MigrationQuarantine" ("id", "runId", "sourceTable", "sourceId", "reason", "payloadJson")
SELECT md5(:'cutover_run_id' || ':GameSession:' || session."id"), :'cutover_run_id', 'GameSession', session."id",
  'missing-character', to_jsonb(session)
FROM "GameSession" session
LEFT JOIN "Character" character ON character."id" = session."characterId"
WHERE character."id" IS NULL
ON CONFLICT ("id") DO NOTHING;

UPDATE "AuthSession"
SET "status" = 'REVOKED', "updatedAt" = CURRENT_TIMESTAMP
WHERE "status" = 'ACTIVE';

-- Job and provider-request rows are derived execution state. Rebuild them for
-- Java recovery instead of preserving leases owned by the stopped runtime.
UPDATE "GenerationJob"
SET "status" = 'READY', "leaseOwner" = NULL, "leaseExpiresAt" = NULL, "updatedAt" = CURRENT_TIMESTAMP
WHERE "status" = 'RUNNING';

UPDATE "GenerationProviderRequest"
SET "status" = 'ABANDONED', "updatedAt" = CURRENT_TIMESTAMP
WHERE "status" IN ('STARTED', 'RECEIVED');

COMMIT;

ALTER TABLE "Character" ALTER COLUMN "worldTemplateId" DROP NOT NULL;
ALTER TABLE "Character" ADD COLUMN "worldRevisionId" TEXT;
ALTER TABLE "Character" ADD CONSTRAINT "Character_worldRevisionId_fkey"
  FOREIGN KEY ("worldRevisionId") REFERENCES "WorldRevision"("id") ON DELETE RESTRICT;
CREATE INDEX "Character_worldRevisionId_idx" ON "Character"("worldRevisionId");

ALTER TABLE "GameSession" ALTER COLUMN "worldTemplateId" DROP NOT NULL;
ALTER TABLE "GameSession" ADD COLUMN "worldRevisionId" TEXT;
ALTER TABLE "GameSession" ADD COLUMN "preferredModelProfileId" TEXT;
ALTER TABLE "GameSession" ADD COLUMN "version" INTEGER NOT NULL DEFAULT 0;
ALTER TABLE "GameSession" ADD COLUMN "snapshotJson" JSONB NOT NULL DEFAULT '{}'::jsonb;
ALTER TABLE "GameSession" ADD CONSTRAINT "GameSession_worldRevisionId_fkey"
  FOREIGN KEY ("worldRevisionId") REFERENCES "WorldRevision"("id") ON DELETE RESTRICT;
ALTER TABLE "GameSession" ADD CONSTRAINT "GameSession_preferredModelProfileId_fkey"
  FOREIGN KEY ("preferredModelProfileId") REFERENCES "ModelProfile"("id") ON DELETE RESTRICT;
ALTER TABLE "GameSession" ADD CONSTRAINT "GameSession_version_nonnegative" CHECK ("version" >= 0);
CREATE INDEX "GameSession_worldRevisionId_idx" ON "GameSession"("worldRevisionId");
CREATE INDEX "GameSession_preferredModelProfileId_idx" ON "GameSession"("preferredModelProfileId");

CREATE TABLE "GenerationAttempt" (
  "id" TEXT NOT NULL,
  "adventureId" TEXT NOT NULL,
  "accountId" TEXT NOT NULL,
  "commandId" TEXT NOT NULL,
  "expectedVersion" INTEGER NOT NULL,
  "kind" TEXT NOT NULL,
  "status" TEXT NOT NULL,
  "modelProfileRevisionId" TEXT NOT NULL,
  "generationPolicyReleaseId" TEXT NOT NULL,
  "providerModel" TEXT,
  "promptTokens" INTEGER,
  "completionTokens" INTEGER,
  "failureCode" TEXT,
  "failureMessage" TEXT,
  "createdAt" TIMESTAMP(3) NOT NULL,
  "completedAt" TIMESTAMP(3),
  "updatedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "GenerationAttempt_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "GenerationAttempt_adventureId_fkey" FOREIGN KEY ("adventureId") REFERENCES "GameSession"("id") ON DELETE CASCADE,
  CONSTRAINT "GenerationAttempt_accountId_fkey" FOREIGN KEY ("accountId") REFERENCES "User"("id") ON DELETE CASCADE,
  CONSTRAINT "GenerationAttempt_modelProfileRevisionId_fkey" FOREIGN KEY ("modelProfileRevisionId") REFERENCES "ModelProfileRevision"("id") ON DELETE RESTRICT,
  CONSTRAINT "GenerationAttempt_generationPolicyReleaseId_fkey" FOREIGN KEY ("generationPolicyReleaseId") REFERENCES "GenerationPolicyRelease"("id") ON DELETE RESTRICT,
  CONSTRAINT "GenerationAttempt_expectedVersion_nonnegative" CHECK ("expectedVersion" >= 0),
  CONSTRAINT "GenerationAttempt_kind_check" CHECK ("kind" IN ('OPENING')),
  CONSTRAINT "GenerationAttempt_status_check" CHECK ("status" IN ('STARTED', 'SUCCEEDED', 'FAILED', 'TIMED_OUT', 'INVALID_OUTPUT'))
);
CREATE UNIQUE INDEX "GenerationAttempt_adventureId_commandId_key" ON "GenerationAttempt"("adventureId", "commandId");
CREATE UNIQUE INDEX "GenerationAttempt_one_active_per_adventure" ON "GenerationAttempt"("adventureId") WHERE "status" = 'STARTED';
CREATE INDEX "GenerationAttempt_accountId_createdAt_idx" ON "GenerationAttempt"("accountId", "createdAt");

CREATE TABLE "QuotaReservation" (
  "id" TEXT NOT NULL,
  "attemptId" TEXT NOT NULL,
  "accountId" TEXT NOT NULL,
  "adventureId" TEXT NOT NULL,
  "quotaPlanRevisionId" TEXT NOT NULL,
  "status" TEXT NOT NULL,
  "reservedTurns" INTEGER NOT NULL,
  "reservedTokens" INTEGER NOT NULL,
  "settledTokens" INTEGER,
  "createdAt" TIMESTAMP(3) NOT NULL,
  "settledAt" TIMESTAMP(3),
  "releasedAt" TIMESTAMP(3),
  "updatedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "QuotaReservation_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "QuotaReservation_attemptId_fkey" FOREIGN KEY ("attemptId") REFERENCES "GenerationAttempt"("id") ON DELETE CASCADE,
  CONSTRAINT "QuotaReservation_accountId_fkey" FOREIGN KEY ("accountId") REFERENCES "User"("id") ON DELETE CASCADE,
  CONSTRAINT "QuotaReservation_adventureId_fkey" FOREIGN KEY ("adventureId") REFERENCES "GameSession"("id") ON DELETE CASCADE,
  CONSTRAINT "QuotaReservation_quotaPlanRevisionId_fkey" FOREIGN KEY ("quotaPlanRevisionId") REFERENCES "QuotaPlanRevision"("id") ON DELETE RESTRICT,
  CONSTRAINT "QuotaReservation_status_check" CHECK ("status" IN ('RESERVED', 'SETTLED', 'RELEASED')),
  CONSTRAINT "QuotaReservation_amounts_nonnegative" CHECK ("reservedTurns" >= 0 AND "reservedTokens" >= 0 AND COALESCE("settledTokens", 0) >= 0)
);
CREATE UNIQUE INDEX "QuotaReservation_attemptId_key" ON "QuotaReservation"("attemptId");
CREATE INDEX "QuotaReservation_accountId_status_idx" ON "QuotaReservation"("accountId", "status");

CREATE TABLE "QuotaUsage" (
  "id" TEXT NOT NULL,
  "reservationId" TEXT NOT NULL,
  "attemptId" TEXT NOT NULL,
  "accountId" TEXT NOT NULL,
  "adventureId" TEXT NOT NULL,
  "turnId" TEXT NOT NULL,
  "turnUnits" INTEGER NOT NULL,
  "promptTokens" INTEGER NOT NULL,
  "completionTokens" INTEGER NOT NULL,
  "occurredAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "QuotaUsage_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "QuotaUsage_reservationId_fkey" FOREIGN KEY ("reservationId") REFERENCES "QuotaReservation"("id") ON DELETE RESTRICT,
  CONSTRAINT "QuotaUsage_attemptId_fkey" FOREIGN KEY ("attemptId") REFERENCES "GenerationAttempt"("id") ON DELETE RESTRICT,
  CONSTRAINT "QuotaUsage_accountId_fkey" FOREIGN KEY ("accountId") REFERENCES "User"("id") ON DELETE CASCADE,
  CONSTRAINT "QuotaUsage_adventureId_fkey" FOREIGN KEY ("adventureId") REFERENCES "GameSession"("id") ON DELETE CASCADE,
  CONSTRAINT "QuotaUsage_turnId_fkey" FOREIGN KEY ("turnId") REFERENCES "GameTurn"("id") ON DELETE RESTRICT,
  CONSTRAINT "QuotaUsage_amounts_nonnegative" CHECK ("turnUnits" >= 0 AND "promptTokens" >= 0 AND "completionTokens" >= 0)
);
CREATE UNIQUE INDEX "QuotaUsage_reservationId_key" ON "QuotaUsage"("reservationId");
CREATE UNIQUE INDEX "QuotaUsage_attemptId_key" ON "QuotaUsage"("attemptId");
CREATE UNIQUE INDEX "QuotaUsage_turnId_key" ON "QuotaUsage"("turnId");
CREATE INDEX "QuotaUsage_accountId_occurredAt_idx" ON "QuotaUsage"("accountId", "occurredAt");

ALTER TABLE "GameTurn" ADD COLUMN "generationAttemptId" TEXT;
ALTER TABLE "GameTurn" ADD CONSTRAINT "GameTurn_generationAttemptId_fkey"
  FOREIGN KEY ("generationAttemptId") REFERENCES "GenerationAttempt"("id") ON DELETE RESTRICT;
CREATE UNIQUE INDEX "GameTurn_generationAttemptId_key" ON "GameTurn"("generationAttemptId") WHERE "generationAttemptId" IS NOT NULL;

INSERT INTO "Permission" ("id", "code", "name", "module", "description", "createdAt", "updatedAt")
VALUES (
  'permission-adventure-play', 'adventure.play', '推进冒险', 'GAME',
  '创建 Adventure 并提交 Player Intent', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
)
ON CONFLICT ("code") DO UPDATE SET
  "name" = EXCLUDED."name",
  "description" = EXCLUDED."description",
  "updatedAt" = EXCLUDED."updatedAt";

INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
SELECT 'rp-adventure-play-' || lower(role."code"), role."id", permission."id", CURRENT_TIMESTAMP
FROM "RoleDefinition" role
CROSS JOIN "Permission" permission
WHERE role."code" IN ('USER', 'TESTER', 'ADMIN') AND permission."code" = 'adventure.play'
ON CONFLICT ("roleId", "permissionId") DO NOTHING;

INSERT INTO "RoleTemplatePermission" ("id", "roleTemplateId", "permissionId", "createdAt")
SELECT 'rtp-adventure-play-' || lower(template."code"), template."id", permission."id", CURRENT_TIMESTAMP
FROM "RoleTemplate" template
CROSS JOIN "Permission" permission
WHERE template."code" = 'PLAYER_BASELINE' AND permission."code" = 'adventure.play'
ON CONFLICT ("roleTemplateId", "permissionId") DO NOTHING;

UPDATE "ClientMenu"
SET "requiredPermissionCode" = 'adventure.play', "updatedAt" = CURRENT_TIMESTAMP
WHERE "id" = 'client-menu-player-adventures';

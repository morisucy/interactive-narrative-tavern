ALTER TABLE "GenerationAttempt"
  ALTER COLUMN "adventureId" DROP NOT NULL;

ALTER TABLE "GenerationAttempt"
  DROP CONSTRAINT "GenerationAttempt_kind_check";
ALTER TABLE "GenerationAttempt"
  ADD CONSTRAINT "GenerationAttempt_kind_check"
    CHECK ("kind" IN ('OPENING', 'CHOICE', 'FREE_TEXT', 'CUSTOM_WORLD'));

ALTER TABLE "QuotaReservation"
  ALTER COLUMN "adventureId" DROP NOT NULL;

ALTER TABLE "QuotaUsage"
  ALTER COLUMN "adventureId" DROP NOT NULL,
  ALTER COLUMN "turnId" DROP NOT NULL;

CREATE UNIQUE INDEX "GenerationAttempt_custom_world_command_key"
  ON "GenerationAttempt"("accountId", "kind", "commandId")
  WHERE "kind" = 'CUSTOM_WORLD';

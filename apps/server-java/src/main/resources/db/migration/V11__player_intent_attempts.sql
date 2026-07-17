ALTER TABLE "GenerationAttempt" ADD COLUMN "intentType" TEXT;
ALTER TABLE "GenerationAttempt" ADD COLUMN "choiceId" TEXT;
ALTER TABLE "GenerationAttempt" ADD COLUMN "freeText" TEXT;
ALTER TABLE "GenerationAttempt" DROP CONSTRAINT "GenerationAttempt_kind_check";
ALTER TABLE "GenerationAttempt" ADD CONSTRAINT "GenerationAttempt_kind_check"
  CHECK ("kind" IN ('OPENING', 'CHOICE', 'FREE_TEXT'));
ALTER TABLE "GenerationAttempt" ADD CONSTRAINT "GenerationAttempt_intent_check"
  CHECK (
    ("kind" = 'OPENING' AND "intentType" IS NULL AND "choiceId" IS NULL AND "freeText" IS NULL)
    OR ("kind" = 'CHOICE' AND "intentType" = 'CHOICE' AND "choiceId" IS NOT NULL AND "freeText" IS NULL)
    OR ("kind" = 'FREE_TEXT' AND "intentType" = 'FREE_TEXT' AND "choiceId" IS NULL AND "freeText" IS NOT NULL)
  );
CREATE INDEX "GenerationAttempt_adventureId_kind_idx" ON "GenerationAttempt"("adventureId", "kind");

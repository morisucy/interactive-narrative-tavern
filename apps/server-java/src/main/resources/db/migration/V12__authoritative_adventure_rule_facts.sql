ALTER TABLE "GameTurn"
  ADD COLUMN "ruleVersion" TEXT,
  ADD COLUMN "ruleFactsJson" JSONB NOT NULL DEFAULT '{}'::jsonb;

ALTER TABLE "GenerationAttempt"
  ADD COLUMN "providerRequestCount" INTEGER NOT NULL DEFAULT 0,
  ADD CONSTRAINT "GenerationAttempt_providerRequestCount_bounds"
    CHECK ("providerRequestCount" BETWEEN 0 AND 2);

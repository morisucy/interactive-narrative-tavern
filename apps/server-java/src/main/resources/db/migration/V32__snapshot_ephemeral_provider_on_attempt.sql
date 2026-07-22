ALTER TABLE "GenerationAttempt"
  ADD COLUMN "ephemeralModelProfileRevisionId" TEXT;

-- Preserve the only revision that V31 had already pinned for an in-flight request.
UPDATE "GenerationAttempt" attempt
SET "ephemeralModelProfileRevisionId" = pinned_request."ephemeralModelProfileRevisionId"
FROM (
  SELECT DISTINCT ON ("attemptId")
    "attemptId", "ephemeralModelProfileRevisionId"
  FROM "GenerationProviderRequest"
  WHERE "ephemeralModelProfileRevisionId" IS NOT NULL
  ORDER BY "attemptId", "requestNo"
) pinned_request
WHERE attempt."id" = pinned_request."attemptId";

ALTER TABLE "GenerationAttempt"
  ADD CONSTRAINT "GenerationAttempt_ephemeral_revision_shape"
  CHECK (
    "ephemeralModelProfileRevisionId" IS NULL
    OR "ephemeralModelProfileRevisionId" LIKE 'test-ephemeral-%'
  );

ALTER TABLE "GenerationProviderRequest"
  ADD COLUMN "ephemeralModelProfileRevisionId" TEXT;

ALTER TABLE "GenerationProviderRequest"
  ADD CONSTRAINT "GenerationProviderRequest_ephemeral_revision_shape"
  CHECK (
    "ephemeralModelProfileRevisionId" IS NULL
    OR "ephemeralModelProfileRevisionId" LIKE 'test-ephemeral-%'
  );

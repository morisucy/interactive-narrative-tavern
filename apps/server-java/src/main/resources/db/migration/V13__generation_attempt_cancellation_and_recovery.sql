ALTER TABLE "GenerationAttempt"
  DROP CONSTRAINT "GenerationAttempt_status_check";
ALTER TABLE "GenerationAttempt"
  ADD CONSTRAINT "GenerationAttempt_status_check"
    CHECK ("status" IN ('STARTED', 'SUCCEEDED', 'FAILED', 'TIMED_OUT', 'INVALID_OUTPUT', 'CANCELLED'));
ALTER TABLE "GenerationAttempt"
  ADD COLUMN "cancellationRequestedAt" TIMESTAMP(3),
  ADD COLUMN "cancelledAt" TIMESTAMP(3),
  ADD COLUMN "promptSnapshot" TEXT NOT NULL DEFAULT '',
  ADD COLUMN "requestTraceId" TEXT;

CREATE TABLE "GenerationProviderRequest" (
  "attemptId" TEXT NOT NULL,
  "requestNo" INTEGER NOT NULL,
  "modelProfileRevisionId" TEXT NOT NULL,
  "providerRouteCode" TEXT NOT NULL,
  "status" TEXT NOT NULL,
  "rawResponseText" TEXT,
  "providerModel" TEXT,
  "promptTokens" INTEGER,
  "completionTokens" INTEGER,
  "failureCode" TEXT,
  "startedAt" TIMESTAMP(3) NOT NULL,
  "responseReceivedAt" TIMESTAMP(3),
  "completedAt" TIMESTAMP(3),
  "updatedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "GenerationProviderRequest_pkey" PRIMARY KEY ("attemptId", "requestNo"),
  CONSTRAINT "GenerationProviderRequest_attemptId_fkey" FOREIGN KEY ("attemptId")
    REFERENCES "GenerationAttempt"("id") ON DELETE CASCADE,
  CONSTRAINT "GenerationProviderRequest_modelProfileRevisionId_fkey" FOREIGN KEY ("modelProfileRevisionId")
    REFERENCES "ModelProfileRevision"("id") ON DELETE RESTRICT,
  CONSTRAINT "GenerationProviderRequest_requestNo_bounds" CHECK ("requestNo" BETWEEN 1 AND 2),
  CONSTRAINT "GenerationProviderRequest_token_counts" CHECK (
    COALESCE("promptTokens", 0) >= 0 AND COALESCE("completionTokens", 0) >= 0
  ),
  CONSTRAINT "GenerationProviderRequest_status_check" CHECK (
    "status" IN ('PLANNED', 'STARTED', 'RECEIVED', 'FAILED', 'TIMED_OUT', 'INVALID_OUTPUT', 'ACCEPTED', 'CANCELLED', 'ABANDONED')
  )
);
CREATE INDEX "GenerationProviderRequest_status_updatedAt_idx"
  ON "GenerationProviderRequest"("status", "updatedAt");

CREATE TABLE "GenerationJob" (
  "id" TEXT NOT NULL,
  "attemptId" TEXT NOT NULL,
  "status" TEXT NOT NULL,
  "leaseOwner" TEXT,
  "leaseExpiresAt" TIMESTAMP(3),
  "deliveryCount" INTEGER NOT NULL DEFAULT 0,
  "lastErrorCode" TEXT,
  "createdAt" TIMESTAMP(3) NOT NULL,
  "completedAt" TIMESTAMP(3),
  "updatedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "GenerationJob_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "GenerationJob_attemptId_fkey" FOREIGN KEY ("attemptId")
    REFERENCES "GenerationAttempt"("id") ON DELETE CASCADE,
  CONSTRAINT "GenerationJob_status_check" CHECK ("status" IN ('READY', 'RUNNING', 'COMPLETED')),
  CONSTRAINT "GenerationJob_deliveryCount_nonnegative" CHECK ("deliveryCount" >= 0),
  CONSTRAINT "GenerationJob_lease_shape" CHECK (
    ("status" = 'RUNNING' AND "leaseOwner" IS NOT NULL AND "leaseExpiresAt" IS NOT NULL)
    OR ("status" IN ('READY', 'COMPLETED') AND "leaseOwner" IS NULL AND "leaseExpiresAt" IS NULL)
  )
);
CREATE UNIQUE INDEX "GenerationJob_attemptId_key" ON "GenerationJob"("attemptId");
CREATE INDEX "GenerationJob_claim_idx" ON "GenerationJob"("status", "leaseExpiresAt", "createdAt");

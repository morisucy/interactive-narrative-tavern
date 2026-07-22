ALTER TABLE "AccountVerificationToken"
  ADD COLUMN "invalidatedAt" TIMESTAMP(3);

UPDATE "AccountVerificationToken" token
SET "invalidatedAt" = CURRENT_TIMESTAMP
WHERE token."usedAt" IS NULL
  AND token."invalidatedAt" IS NULL
  AND EXISTS (
    SELECT 1 FROM "AccountVerificationToken" newer
    WHERE newer."userId" = token."userId"
      AND newer."usedAt" IS NULL
      AND newer."invalidatedAt" IS NULL
      AND (newer."createdAt", newer."id") > (token."createdAt", token."id")
  );

ALTER TABLE "AccountVerificationToken"
  ADD CONSTRAINT "AccountVerificationToken_id_userId_key" UNIQUE ("id", "userId");

CREATE UNIQUE INDEX "AccountVerificationToken_one_live_per_user_key"
  ON "AccountVerificationToken"("userId")
  WHERE "usedAt" IS NULL AND "invalidatedAt" IS NULL;

CREATE TABLE "AccountMailDelivery" (
  "id" TEXT NOT NULL,
  "userId" TEXT NOT NULL,
  "verificationTokenId" TEXT NOT NULL,
  "kind" TEXT NOT NULL,
  "status" TEXT NOT NULL,
  "attemptCount" INTEGER NOT NULL DEFAULT 0,
  "lastAttemptAt" TIMESTAMP(3),
  "lastErrorCode" TEXT,
  "expiresAt" TIMESTAMP(3) NOT NULL,
  "createdAt" TIMESTAMP(3) NOT NULL,
  "updatedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "AccountMailDelivery_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "AccountMailDelivery_userId_fkey"
    FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT "AccountMailDelivery_verificationToken_owner_fkey"
    FOREIGN KEY ("verificationTokenId", "userId")
    REFERENCES "AccountVerificationToken"("id", "userId") ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT "AccountMailDelivery_verificationTokenId_key" UNIQUE ("verificationTokenId"),
  CONSTRAINT "AccountMailDelivery_kind_check" CHECK ("kind" = 'EMAIL_VERIFICATION'),
  CONSTRAINT "AccountMailDelivery_status_check"
    CHECK ("status" IN ('PENDING', 'SENT', 'RETRYABLE_FAILED')),
  CONSTRAINT "AccountMailDelivery_attemptCount_check" CHECK ("attemptCount" >= 0)
);

CREATE INDEX "AccountMailDelivery_userId_createdAt_idx"
  ON "AccountMailDelivery"("userId", "createdAt" DESC);

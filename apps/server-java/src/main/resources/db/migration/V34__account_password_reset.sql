CREATE TABLE "AccountPasswordResetToken" (
  "id" TEXT NOT NULL,
  "userId" TEXT NOT NULL,
  "tokenHash" TEXT NOT NULL,
  "expiresAt" TIMESTAMP(3) NOT NULL,
  "usedAt" TIMESTAMP(3),
  "invalidatedAt" TIMESTAMP(3),
  "createdAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "AccountPasswordResetToken_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "AccountPasswordResetToken_userId_fkey"
    FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT "AccountPasswordResetToken_id_userId_key" UNIQUE ("id", "userId"),
  CONSTRAINT "AccountPasswordResetToken_expiry_check" CHECK ("expiresAt" > "createdAt"),
  CONSTRAINT "AccountPasswordResetToken_terminal_state_check"
    CHECK ("usedAt" IS NULL OR "invalidatedAt" IS NULL),
  CONSTRAINT "AccountPasswordResetToken_usedAt_check"
    CHECK ("usedAt" IS NULL OR "usedAt" >= "createdAt"),
  CONSTRAINT "AccountPasswordResetToken_invalidatedAt_check"
    CHECK ("invalidatedAt" IS NULL OR "invalidatedAt" >= "createdAt")
);

CREATE UNIQUE INDEX "AccountPasswordResetToken_tokenHash_key"
  ON "AccountPasswordResetToken"("tokenHash");
CREATE UNIQUE INDEX "AccountPasswordResetToken_one_live_per_user_key"
  ON "AccountPasswordResetToken"("userId")
  WHERE "usedAt" IS NULL AND "invalidatedAt" IS NULL;

ALTER TABLE "AccountMailDelivery"
  ALTER COLUMN "verificationTokenId" DROP NOT NULL,
  ADD COLUMN "passwordResetTokenId" TEXT,
  ADD COLUMN "tokenReferenceId" TEXT;

UPDATE "AccountMailDelivery"
SET "tokenReferenceId" = "verificationTokenId";

ALTER TABLE "AccountMailDelivery"
  ALTER COLUMN "tokenReferenceId" SET NOT NULL;

ALTER TABLE "AccountMailDelivery"
  DROP CONSTRAINT "AccountMailDelivery_kind_check",
  DROP CONSTRAINT "AccountMailDelivery_verificationToken_owner_fkey",
  ADD CONSTRAINT "AccountMailDelivery_verificationToken_owner_fkey"
    FOREIGN KEY ("verificationTokenId", "userId")
    REFERENCES "AccountVerificationToken"("id", "userId")
    ON DELETE SET NULL ("verificationTokenId") ON UPDATE CASCADE,
  ADD CONSTRAINT "AccountMailDelivery_passwordResetToken_owner_fkey"
    FOREIGN KEY ("passwordResetTokenId", "userId")
    REFERENCES "AccountPasswordResetToken"("id", "userId")
    ON DELETE SET NULL ("passwordResetTokenId") ON UPDATE CASCADE,
  ADD CONSTRAINT "AccountMailDelivery_passwordResetTokenId_key" UNIQUE ("passwordResetTokenId"),
  ADD CONSTRAINT "AccountMailDelivery_kind_check"
    CHECK ("kind" IN ('EMAIL_VERIFICATION', 'PASSWORD_RESET')),
  ADD CONSTRAINT "AccountMailDelivery_purpose_token_check" CHECK (
    (
      "kind" = 'EMAIL_VERIFICATION'
      AND "passwordResetTokenId" IS NULL
      AND ("verificationTokenId" IS NULL OR "tokenReferenceId" = "verificationTokenId")
    )
    OR
    (
      "kind" = 'PASSWORD_RESET'
      AND "verificationTokenId" IS NULL
      AND ("passwordResetTokenId" IS NULL OR "tokenReferenceId" = "passwordResetTokenId")
    )
  );

CREATE INDEX "AccountMailDelivery_userId_kind_createdAt_idx"
  ON "AccountMailDelivery"("userId", "kind", "createdAt" DESC);

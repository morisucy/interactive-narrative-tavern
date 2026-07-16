CREATE TABLE "AccountVerificationToken" (
  "id" TEXT NOT NULL,
  "userId" TEXT NOT NULL,
  "tokenHash" TEXT NOT NULL,
  "expiresAt" TIMESTAMP(3) NOT NULL,
  "usedAt" TIMESTAMP(3),
  "createdAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "AccountVerificationToken_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "AccountVerificationToken_userId_fkey"
    FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE UNIQUE INDEX "AccountVerificationToken_tokenHash_key"
  ON "AccountVerificationToken"("tokenHash");
CREATE INDEX "AccountVerificationToken_userId_expiresAt_idx"
  ON "AccountVerificationToken"("userId", "expiresAt");

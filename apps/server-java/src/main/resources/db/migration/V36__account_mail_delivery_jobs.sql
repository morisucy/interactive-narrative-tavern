ALTER TABLE "AccountMailDelivery"
  ADD COLUMN "replacesDeliveryId" TEXT,
  ADD COLUMN "terminalReasonCode" TEXT;

ALTER TABLE "AccountMailDelivery"
  DROP CONSTRAINT "AccountMailDelivery_failure_state_check";

-- A pre-V36 PENDING row may have crossed the SMTP boundary before the process
-- stopped. Without a provider receipt it is unsafe to send that token again.
UPDATE "AccountMailDelivery"
SET "status" = 'DELIVERY_INDETERMINATE',
    "failureClass" = 'INDETERMINATE',
    "lastErrorCode" = 'LEGACY_RECOVERY_STATE_UNKNOWN',
    "terminalReasonCode" = 'LEGACY_RECOVERY_STATE_UNKNOWN',
    "updatedAt" = GREATEST("updatedAt", CURRENT_TIMESTAMP)
WHERE "status" = 'PENDING';

UPDATE "AccountMailDelivery"
SET "terminalReasonCode" = "lastErrorCode"
WHERE "status" IN ('RETRYABLE_FAILED', 'PERMANENT_FAILED', 'DELIVERY_INDETERMINATE')
  AND "terminalReasonCode" IS NULL;

ALTER TABLE "AccountMailDelivery"
  DROP CONSTRAINT "AccountMailDelivery_status_check",
  ADD CONSTRAINT "AccountMailDelivery_status_check" CHECK (
    "status" IN (
      'PENDING',
      'SENT',
      'RETRYABLE_FAILED',
      'PERMANENT_FAILED',
      'DELIVERY_INDETERMINATE',
      'SUPERSEDED',
      'EXPIRED'
    )
  ),
  ADD CONSTRAINT "AccountMailDelivery_failure_state_check" CHECK (
    (
      "status" IN ('PENDING', 'SENT')
      AND "failureClass" IS NULL
      AND "lastErrorCode" IS NULL
      AND "terminalReasonCode" IS NULL
    )
    OR (
      "status" = 'RETRYABLE_FAILED'
      AND "failureClass" = 'TRANSIENT'
      AND "lastErrorCode" IS NOT NULL
      AND "lastErrorCode" ~ '^[A-Z][A-Z0-9_]*$'
      AND "terminalReasonCode" IS NOT NULL
      AND "terminalReasonCode" ~ '^[A-Z][A-Z0-9_]*$'
    )
    OR (
      "status" = 'PERMANENT_FAILED'
      AND "failureClass" = 'PERMANENT'
      AND "lastErrorCode" IS NOT NULL
      AND "lastErrorCode" ~ '^[A-Z][A-Z0-9_]*$'
      AND "terminalReasonCode" IS NOT NULL
      AND "terminalReasonCode" ~ '^[A-Z][A-Z0-9_]*$'
    )
    OR (
      "status" = 'DELIVERY_INDETERMINATE'
      AND "failureClass" = 'INDETERMINATE'
      AND "lastErrorCode" IS NOT NULL
      AND "lastErrorCode" ~ '^[A-Z][A-Z0-9_]*$'
      AND "terminalReasonCode" IS NOT NULL
      AND "terminalReasonCode" ~ '^[A-Z][A-Z0-9_]*$'
    )
    OR (
      "status" IN ('SUPERSEDED', 'EXPIRED')
      AND "failureClass" IS NULL
      AND "lastErrorCode" IS NULL
      AND "terminalReasonCode" IS NOT NULL
      AND "terminalReasonCode" ~ '^[A-Z][A-Z0-9_]*$'
    )
  ),
  ADD CONSTRAINT "AccountMailDelivery_replacesDeliveryId_key" UNIQUE ("replacesDeliveryId"),
  ADD CONSTRAINT "AccountMailDelivery_replacesDeliveryId_fkey"
    FOREIGN KEY ("replacesDeliveryId") REFERENCES "AccountMailDelivery"("id")
    ON DELETE SET NULL ON UPDATE CASCADE,
  ADD CONSTRAINT "AccountMailDelivery_replacement_shape_check" CHECK (
    "replacesDeliveryId" IS NULL OR "replacesDeliveryId" <> "id"
  );

CREATE TABLE "AccountMailDeliveryJob" (
  "deliveryId" TEXT NOT NULL,
  "status" TEXT NOT NULL,
  "nextAttemptAt" TIMESTAMPTZ(3),
  "leaseOwner" TEXT,
  "leaseExpiresAt" TIMESTAMPTZ(3),
  "fenceToken" BIGINT NOT NULL DEFAULT 0,
  "claimCount" INTEGER NOT NULL DEFAULT 0,
  "providerStartedAt" TIMESTAMPTZ(3),
  "lastFailureClass" TEXT,
  "lastErrorCode" TEXT,
  "completedAt" TIMESTAMPTZ(3),
  "createdAt" TIMESTAMPTZ(3) NOT NULL,
  "updatedAt" TIMESTAMPTZ(3) NOT NULL,
  CONSTRAINT "AccountMailDeliveryJob_pkey" PRIMARY KEY ("deliveryId"),
  CONSTRAINT "AccountMailDeliveryJob_deliveryId_fkey"
    FOREIGN KEY ("deliveryId") REFERENCES "AccountMailDelivery"("id")
    ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT "AccountMailDeliveryJob_status_check" CHECK (
    "status" IN (
      'READY',
      'RUNNING',
      'COMPLETED',
      'DEAD_LETTER',
      'RECONCILIATION_REQUIRED'
    )
  ),
  CONSTRAINT "AccountMailDeliveryJob_counter_check" CHECK (
    "fenceToken" >= 0 AND "claimCount" >= 0 AND "fenceToken" = "claimCount"
  ),
  CONSTRAINT "AccountMailDeliveryJob_state_shape_check" CHECK (
    (
      "status" = 'READY'
      AND "nextAttemptAt" IS NOT NULL
      AND "leaseOwner" IS NULL
      AND "leaseExpiresAt" IS NULL
      AND "providerStartedAt" IS NULL
      AND "completedAt" IS NULL
    )
    OR (
      "status" = 'RUNNING'
      AND "nextAttemptAt" IS NULL
      AND "leaseOwner" IS NOT NULL
      AND BTRIM("leaseOwner") <> ''
      AND "leaseExpiresAt" IS NOT NULL
      AND "fenceToken" > 0
      AND "completedAt" IS NULL
    )
    OR (
      "status" IN ('COMPLETED', 'DEAD_LETTER', 'RECONCILIATION_REQUIRED')
      AND "nextAttemptAt" IS NULL
      AND "leaseOwner" IS NULL
      AND "leaseExpiresAt" IS NULL
      AND "completedAt" IS NOT NULL
    )
  ),
  CONSTRAINT "AccountMailDeliveryJob_failure_state_check" CHECK (
    (
      "status" IN ('READY', 'RUNNING')
      AND (
        ("lastFailureClass" IS NULL AND "lastErrorCode" IS NULL)
        OR (
          "lastFailureClass" = 'TRANSIENT'
          AND "lastErrorCode" IS NOT NULL
          AND "lastErrorCode" ~ '^[A-Z][A-Z0-9_]*$'
        )
      )
    )
    OR (
      "status" = 'COMPLETED'
      AND "lastFailureClass" IS NULL
      AND "lastErrorCode" IS NULL
    )
    OR (
      "status" = 'DEAD_LETTER'
      AND "lastFailureClass" IN ('TRANSIENT', 'PERMANENT')
      AND "lastErrorCode" IS NOT NULL
      AND "lastErrorCode" ~ '^[A-Z][A-Z0-9_]*$'
    )
    OR (
      "status" = 'RECONCILIATION_REQUIRED'
      AND "lastFailureClass" = 'INDETERMINATE'
      AND "lastErrorCode" IS NOT NULL
      AND "lastErrorCode" ~ '^[A-Z][A-Z0-9_]*$'
    )
  ),
  CONSTRAINT "AccountMailDeliveryJob_timestamp_check" CHECK (
    "updatedAt" >= "createdAt"
    AND ("nextAttemptAt" IS NULL OR "nextAttemptAt" >= "createdAt")
    AND ("providerStartedAt" IS NULL OR "providerStartedAt" >= "createdAt")
    AND ("completedAt" IS NULL OR "completedAt" >= "createdAt")
    AND ("providerStartedAt" IS NULL OR "providerStartedAt" <= "updatedAt")
    AND ("completedAt" IS NULL OR "completedAt" <= "updatedAt")
    AND (
      "status" <> 'RUNNING'
      OR "leaseExpiresAt" > "updatedAt"
    )
  )
);

CREATE INDEX "AccountMailDeliveryJob_claim_idx"
  ON "AccountMailDeliveryJob"("nextAttemptAt", "createdAt", "deliveryId")
  WHERE "status" = 'READY';
CREATE INDEX "AccountMailDeliveryJob_expired_lease_idx"
  ON "AccountMailDeliveryJob"("leaseExpiresAt", "deliveryId")
  WHERE "status" = 'RUNNING';
CREATE INDEX "AccountMailDeliveryJob_diagnostics_idx"
  ON "AccountMailDeliveryJob"("status", "updatedAt" DESC, "deliveryId");

CREATE TABLE "AccountMailDeliveryPayload" (
  "deliveryId" TEXT NOT NULL,
  "formatVersion" INTEGER NOT NULL,
  "keyId" TEXT NOT NULL,
  "nonce" BYTEA NOT NULL,
  "ciphertext" BYTEA NOT NULL,
  "recoverableUntil" TIMESTAMP(3) NOT NULL,
  "createdAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "AccountMailDeliveryPayload_pkey" PRIMARY KEY ("deliveryId"),
  CONSTRAINT "AccountMailDeliveryPayload_deliveryId_fkey"
    FOREIGN KEY ("deliveryId") REFERENCES "AccountMailDelivery"("id")
    ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT "AccountMailDeliveryPayload_format_check" CHECK ("formatVersion" = 1),
  CONSTRAINT "AccountMailDeliveryPayload_key_check" CHECK (
    CHAR_LENGTH("keyId") BETWEEN 1 AND 128 AND "keyId" = BTRIM("keyId")
  ),
  CONSTRAINT "AccountMailDeliveryPayload_cipher_shape_check" CHECK (
    OCTET_LENGTH("nonce") = 12 AND OCTET_LENGTH("ciphertext") >= 16
  ),
  CONSTRAINT "AccountMailDeliveryPayload_recovery_window_check" CHECK (
    "recoverableUntil" > "createdAt"
  )
);

-- Historical deliveries have no protected payload. They are represented by a
-- terminal Job so diagnostics are complete, but none can enter the claim path.
INSERT INTO "AccountMailDeliveryJob" (
  "deliveryId",
  "status",
  "nextAttemptAt",
  "leaseOwner",
  "leaseExpiresAt",
  "fenceToken",
  "claimCount",
  "providerStartedAt",
  "lastFailureClass",
  "lastErrorCode",
  "completedAt",
  "createdAt",
  "updatedAt"
)
SELECT
  delivery."id",
  CASE delivery."status"
    WHEN 'SENT' THEN 'COMPLETED'
    WHEN 'DELIVERY_INDETERMINATE' THEN 'RECONCILIATION_REQUIRED'
    ELSE 'DEAD_LETTER'
  END,
  NULL,
  NULL,
  NULL,
  0,
  0,
  NULL,
  delivery."failureClass",
  delivery."lastErrorCode",
  GREATEST(
    delivery."createdAt",
    COALESCE(delivery."lastAttemptAt", delivery."createdAt"),
    delivery."updatedAt"
  ),
  delivery."createdAt",
  GREATEST(
    delivery."createdAt",
    COALESCE(delivery."lastAttemptAt", delivery."createdAt"),
    delivery."updatedAt"
  )
FROM "AccountMailDelivery" delivery;

ALTER TABLE "AccountMailDelivery"
  ADD COLUMN "failureClass" TEXT;

UPDATE "AccountMailDelivery"
SET "failureClass" = 'TRANSIENT',
    "lastErrorCode" = COALESCE("lastErrorCode", 'DELIVERY_UNAVAILABLE')
WHERE "status" = 'RETRYABLE_FAILED';

ALTER TABLE "AccountMailDelivery"
  DROP CONSTRAINT "AccountMailDelivery_status_check",
  ADD CONSTRAINT "AccountMailDelivery_status_check" CHECK (
    "status" IN (
      'PENDING',
      'SENT',
      'RETRYABLE_FAILED',
      'PERMANENT_FAILED',
      'DELIVERY_INDETERMINATE'
    )
  ),
  ADD CONSTRAINT "AccountMailDelivery_failure_state_check" CHECK (
    (
      "status" IN ('PENDING', 'SENT')
      AND "failureClass" IS NULL
      AND "lastErrorCode" IS NULL
    )
    OR (
      "status" = 'RETRYABLE_FAILED'
      AND "failureClass" = 'TRANSIENT'
      AND "lastErrorCode" IS NOT NULL
      AND "lastErrorCode" ~ '^[A-Z][A-Z0-9_]*$'
    )
    OR (
      "status" = 'PERMANENT_FAILED'
      AND "failureClass" = 'PERMANENT'
      AND "lastErrorCode" IS NOT NULL
      AND "lastErrorCode" ~ '^[A-Z][A-Z0-9_]*$'
    )
    OR (
      "status" = 'DELIVERY_INDETERMINATE'
      AND "failureClass" = 'INDETERMINATE'
      AND "lastErrorCode" IS NOT NULL
      AND "lastErrorCode" ~ '^[A-Z][A-Z0-9_]*$'
    )
  );

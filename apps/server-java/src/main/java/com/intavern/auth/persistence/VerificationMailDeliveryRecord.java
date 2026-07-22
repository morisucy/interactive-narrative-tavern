package com.intavern.auth.persistence;

import java.time.Instant;

public record VerificationMailDeliveryRecord(
  String deliveryId,
  String accountId,
  String status,
  int attemptCount,
  Instant lastAttemptAt,
  String lastErrorCode,
  Instant expiresAt,
  Instant createdAt,
  Instant updatedAt
) {
}

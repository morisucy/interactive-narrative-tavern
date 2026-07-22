package com.intavern.auth.persistence;

import com.intavern.auth.MailDeliveryFailureClass;
import java.time.Instant;

public record VerificationMailDeliveryRecord(
  String deliveryId,
  String accountId,
  String status,
  MailDeliveryFailureClass failureClass,
  int attemptCount,
  Instant lastAttemptAt,
  String lastErrorCode,
  Instant expiresAt,
  Instant createdAt,
  Instant updatedAt
) {
}

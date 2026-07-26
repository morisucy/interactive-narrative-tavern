package com.intavern.auth.persistence;

import com.intavern.auth.MailDeliveryFailureClass;
import java.time.Instant;

public record AccountMailDeliveryJobRow(
  String jobId,
  String deliveryId,
  String status,
  Instant nextAttemptAt,
  String leaseOwner,
  Instant leaseExpiresAt,
  long fenceToken,
  int claimCount,
  Instant providerStartedAt,
  MailDeliveryFailureClass lastFailureClass,
  String lastErrorCode,
  Instant completedAt,
  Instant createdAt,
  Instant updatedAt
) {
}

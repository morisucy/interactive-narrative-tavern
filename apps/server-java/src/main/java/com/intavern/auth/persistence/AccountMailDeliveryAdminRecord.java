package com.intavern.auth.persistence;

import com.intavern.auth.MailDeliveryFailureClass;
import java.time.Instant;

/** Sanitized Account Mail Delivery projection for account support and operations. */
public record AccountMailDeliveryAdminRecord(
  String deliveryId,
  String accountId,
  String purpose,
  String status,
  MailDeliveryFailureClass failureClass,
  int attemptCount,
  Instant lastAttemptAt,
  String lastErrorCode,
  String terminalReasonCode,
  Instant expiresAt,
  Instant createdAt,
  Instant updatedAt,
  String jobStatus,
  Instant providerStartedAt,
  String tokenState,
  String replacesDeliveryId,
  String reconciliationDecision,
  String resolutionAction,
  String successorDeliveryId,
  Instant resolvedAt
) {
}

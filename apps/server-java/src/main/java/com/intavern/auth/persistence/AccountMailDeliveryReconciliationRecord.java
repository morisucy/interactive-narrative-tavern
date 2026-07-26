package com.intavern.auth.persistence;

import com.intavern.auth.MailDeliveryFailureClass;
import java.time.Instant;

/** Immutable evidence and outcome of one completed Mail Delivery reconciliation. */
public record AccountMailDeliveryReconciliationRecord(
  String deliveryId,
  String accountId,
  String purpose,
  String decision,
  String evidenceSource,
  String evidenceReference,
  String reason,
  MailDeliveryFailureClass priorFailureClass,
  String priorErrorCode,
  String resolutionAction,
  String successorDeliveryId,
  String operatorUserId,
  String requestId,
  Instant resolvedAt
) {
}

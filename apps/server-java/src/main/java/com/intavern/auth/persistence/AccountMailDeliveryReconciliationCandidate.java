package com.intavern.auth.persistence;

import com.intavern.auth.MailDeliveryFailureClass;

/** Locked Job and Delivery facts required to decide one quarantined Mail Delivery. */
public record AccountMailDeliveryReconciliationCandidate(
  String deliveryId,
  String accountId,
  String purpose,
  String deliveryStatus,
  MailDeliveryFailureClass failureClass,
  String lastErrorCode,
  String jobStatus,
  String tokenReferenceId
) {
}

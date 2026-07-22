package com.intavern.auth;

import com.intavern.auth.persistence.AccountMailDeliveryMapper;
import com.intavern.auth.persistence.VerificationMailDeliveryRecord;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Owns the single atomic transition from a pending Mail Delivery to its terminal decision. */
@Service
public class AccountMailDeliveryStatusService {

  private final AccountMailDeliveryMapper mapper;

  public AccountMailDeliveryStatusService(AccountMailDeliveryMapper mapper) {
    this.mapper = Objects.requireNonNull(mapper, "mapper");
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void markSent(String deliveryId, Instant attemptedAt) {
    Objects.requireNonNull(deliveryId, "deliveryId");
    Objects.requireNonNull(attemptedAt, "attemptedAt");
    if (mapper.markSent(deliveryId, attemptedAt) != 1) {
      assertTerminalState(deliveryId, "SENT", null, null);
    }
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void markFailure(
    String deliveryId,
    MailDeliveryFailureClass failureClass,
    String errorCode,
    Instant attemptedAt
  ) {
    Objects.requireNonNull(deliveryId, "deliveryId");
    Objects.requireNonNull(failureClass, "failureClass");
    errorCode = MailDeliveryFailure.requireStableErrorCode(errorCode);
    Objects.requireNonNull(attemptedAt, "attemptedAt");
    String status = statusFor(failureClass);
    if (mapper.markFailure(
      deliveryId, status, failureClass.name(), errorCode, attemptedAt
    ) != 1) {
      assertTerminalState(deliveryId, status, failureClass, errorCode);
    }
  }

  private String statusFor(MailDeliveryFailureClass failureClass) {
    return switch (failureClass) {
      case TRANSIENT -> "RETRYABLE_FAILED";
      case PERMANENT -> "PERMANENT_FAILED";
      case INDETERMINATE -> "DELIVERY_INDETERMINATE";
    };
  }

  private void assertTerminalState(
    String deliveryId,
    String expectedStatus,
    MailDeliveryFailureClass expectedFailureClass,
    String expectedErrorCode
  ) {
    VerificationMailDeliveryRecord delivery = mapper.findById(deliveryId)
      .orElseThrow(() -> conflict(deliveryId));
    if (!expectedStatus.equals(delivery.status())
      || !Objects.equals(expectedFailureClass, delivery.failureClass())
      || !Objects.equals(expectedErrorCode, delivery.lastErrorCode())) {
      throw conflict(deliveryId);
    }
  }

  private IllegalStateException conflict(String deliveryId) {
    return new IllegalStateException("Account Mail Delivery has a conflicting state: " + deliveryId);
  }
}

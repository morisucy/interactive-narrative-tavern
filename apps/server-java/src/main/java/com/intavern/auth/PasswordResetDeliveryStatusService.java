package com.intavern.auth;

import com.intavern.auth.persistence.PasswordResetMapper;
import com.intavern.auth.persistence.VerificationMailDeliveryRecord;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PasswordResetDeliveryStatusService {

  private final PasswordResetMapper mapper;

  public PasswordResetDeliveryStatusService(PasswordResetMapper mapper) {
    this.mapper = mapper;
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void markSent(String deliveryId, Instant attemptedAt) {
    if (mapper.markDeliverySent(deliveryId, attemptedAt) != 1) {
      assertTerminalState(deliveryId, "SENT", null);
    }
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void markRetryableFailure(String deliveryId, String errorCode, Instant attemptedAt) {
    if (mapper.markDeliveryFailed(deliveryId, errorCode, attemptedAt) != 1) {
      assertTerminalState(deliveryId, "RETRYABLE_FAILED", errorCode);
    }
  }

  private void assertTerminalState(String deliveryId, String expectedStatus, String expectedErrorCode) {
    VerificationMailDeliveryRecord delivery = mapper.findDeliveryById(deliveryId)
      .orElseThrow(() -> conflict(deliveryId));
    if (!expectedStatus.equals(delivery.status())
      || !java.util.Objects.equals(expectedErrorCode, delivery.lastErrorCode())) {
      throw conflict(deliveryId);
    }
  }

  private IllegalStateException conflict(String deliveryId) {
    return new IllegalStateException("Password reset delivery has a conflicting state: " + deliveryId);
  }
}

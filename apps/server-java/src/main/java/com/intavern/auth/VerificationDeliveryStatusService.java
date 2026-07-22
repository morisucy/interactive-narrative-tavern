package com.intavern.auth;

import com.intavern.auth.persistence.AuthMapper;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VerificationDeliveryStatusService {

  private final AuthMapper authMapper;

  public VerificationDeliveryStatusService(AuthMapper authMapper) {
    this.authMapper = authMapper;
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void markSent(String deliveryId, Instant attemptedAt) {
    authMapper.markVerificationMailDeliverySent(deliveryId, attemptedAt);
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void markRetryableFailure(String deliveryId, String errorCode, Instant attemptedAt) {
    authMapper.markVerificationMailDeliveryFailed(deliveryId, errorCode, attemptedAt);
  }
}

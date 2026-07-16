package com.intavern.security;

import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class PrivilegedActionGuard {

  static final Duration STEP_UP_WINDOW = Duration.ofMinutes(10);

  private final StepUpMapper stepUpMapper;
  private final Clock clock;

  public PrivilegedActionGuard(StepUpMapper stepUpMapper, Clock clock) {
    this.stepUpMapper = stepUpMapper;
    this.clock = clock;
  }

  public void requireRecentPasswordStepUp() {
    String sessionId = CurrentUserContext.require().session().sessionId();
    Instant authenticatedAt = stepUpMapper.findStepUpAuthenticatedAt(sessionId);
    Instant oldestAccepted = clock.instant().minus(STEP_UP_WINDOW);
    if (authenticatedAt == null || authenticatedAt.isBefore(oldestAccepted)) {
      throw new BusinessException(ErrorCode.STEP_UP_REQUIRED);
    }
  }
}

package com.intavern.auth;

import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.config.PasswordResetProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class InMemoryPasswordResetRateLimiter implements PasswordResetRateLimiter {

  private static final int MAX_TRACKED_KEYS = 20_000;

  private final PasswordResetProperties properties;
  private final Clock clock;
  private final Map<String, AttemptWindow> emailWindows = new LinkedHashMap<>();
  private final Map<String, AttemptWindow> ipWindows = new LinkedHashMap<>();

  public InMemoryPasswordResetRateLimiter(PasswordResetProperties properties, Clock clock) {
    this.properties = properties;
    this.clock = clock;
  }

  @Override
  public synchronized void check(String email, String sourceIp) {
    Instant now = clock.instant();
    increment(emailWindows, email.trim().toLowerCase(Locale.ROOT), properties.emailLimit(), now);
    increment(ipWindows, sourceIp == null ? "unknown" : sourceIp, properties.ipLimit(), now);
  }

  private void increment(Map<String, AttemptWindow> windows, String key, int limit, Instant now) {
    AttemptWindow current = windows.get(key);
    if (current == null || !current.startedAt().plusSeconds(properties.rateWindowSeconds()).isAfter(now)) {
      windows.put(key, new AttemptWindow(now, 1));
      trim(windows);
      return;
    }
    if (current.attempts() >= limit) {
      throw new BusinessException(ErrorCode.RATE_LIMITED);
    }
    windows.put(key, new AttemptWindow(current.startedAt(), current.attempts() + 1));
  }

  private void trim(Map<String, AttemptWindow> windows) {
    while (windows.size() > MAX_TRACKED_KEYS) {
      windows.remove(windows.keySet().iterator().next());
    }
  }

  private record AttemptWindow(Instant startedAt, int attempts) {
  }
}

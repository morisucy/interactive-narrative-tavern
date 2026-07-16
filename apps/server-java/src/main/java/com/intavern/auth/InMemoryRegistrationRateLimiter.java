package com.intavern.auth;

import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.config.AppProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class InMemoryRegistrationRateLimiter implements RegistrationRateLimiter {

  private static final int MAX_TRACKED_KEYS = 20_000;

  private final int emailLimit;
  private final int sourceIpLimit;
  private final long windowSeconds;
  private final Clock clock;
  private final Map<String, AttemptWindow> emailWindows = new LinkedHashMap<>();
  private final Map<String, AttemptWindow> sourceIpWindows = new LinkedHashMap<>();

  public InMemoryRegistrationRateLimiter(AppProperties appProperties, Clock clock) {
    this.emailLimit = appProperties.auth().registrationEmailLimit();
    this.sourceIpLimit = appProperties.auth().registrationIpLimit();
    this.windowSeconds = appProperties.auth().registrationWindowSeconds();
    this.clock = clock;
  }

  @Override
  public synchronized void check(String email, String sourceIp) {
    Instant now = clock.instant();
    increment(emailWindows, email.trim().toLowerCase(Locale.ROOT), emailLimit, now);
    increment(sourceIpWindows, sourceIp == null ? "unknown" : sourceIp, sourceIpLimit, now);
  }

  private void increment(Map<String, AttemptWindow> windows, String key, int limit, Instant now) {
    AttemptWindow existing = windows.get(key);
    if (existing == null || !existing.startedAt().plusSeconds(windowSeconds).isAfter(now)) {
      windows.put(key, new AttemptWindow(now, 1));
      trim(windows);
      return;
    }
    if (existing.attempts() >= limit) {
      throw new BusinessException(ErrorCode.RATE_LIMITED);
    }
    windows.put(key, new AttemptWindow(existing.startedAt(), existing.attempts() + 1));
  }

  private void trim(Map<String, AttemptWindow> windows) {
    while (windows.size() > MAX_TRACKED_KEYS) {
      windows.remove(windows.keySet().iterator().next());
    }
  }

  private record AttemptWindow(Instant startedAt, int attempts) {
  }
}

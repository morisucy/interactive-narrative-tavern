package com.intavern.config;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "intavern.password-reset")
public record PasswordResetProperties(
  @Positive long tokenTtlSeconds,
  @PositiveOrZero long requestCooldownSeconds,
  @Positive int emailLimit,
  @Positive int ipLimit,
  @Positive long rateWindowSeconds
) {
}

package com.intavern.config;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "intavern.email-verification")
public record EmailVerificationProperties(
  boolean bypassEnabled,
  @Positive long tokenTtlSeconds,
  @PositiveOrZero long resendCooldownSeconds
) {
}

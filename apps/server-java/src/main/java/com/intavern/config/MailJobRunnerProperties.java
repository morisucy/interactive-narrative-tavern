package com.intavern.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "intavern.mail-job.runner")
public record MailJobRunnerProperties(
  boolean enabled,
  @Min(1) @Max(10) int maxAttempts,
  @Min(1_000) long leaseDurationMs,
  @Min(250) long leaseRenewIntervalMs,
  @Min(100) long baseRetryDelayMs,
  @Min(100) long maxRetryDelayMs,
  @Min(100) long pollIntervalMs,
  @Min(0) long shutdownGraceMs
) {

  public MailJobRunnerProperties {
    if (leaseRenewIntervalMs >= leaseDurationMs) {
      throw new IllegalArgumentException("Mail Job lease renewal must run before lease expiry");
    }
    if (baseRetryDelayMs > maxRetryDelayMs) {
      throw new IllegalArgumentException("Mail Job base retry delay cannot exceed its maximum");
    }
  }
}

package com.intavern.config;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "intavern.generation-recovery")
public record GenerationRecoveryProperties(
  @Min(1000) long leaseDurationMs,
  @Min(0) long readyDelayMs
) {
}

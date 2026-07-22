package com.intavern.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "intavern.test-console")
public record TestConsoleProperties(
  boolean enabled,
  @Min(1) @Max(86400) long maxScenarioTtlSeconds,
  @Min(1) @Max(86400) long startupScenarioTtlSeconds,
  List<@NotBlank String> trustedFakeIpHosts
) {
}

package com.intavern.config;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Deployment-owned Provider Route catalog exposed to generation governance by code only. */
@Validated
@ConfigurationProperties(prefix = "intavern.generation-governance")
public record GenerationGovernanceProperties(
  @NotEmpty List<String> registeredProviderRoutes
) {
}

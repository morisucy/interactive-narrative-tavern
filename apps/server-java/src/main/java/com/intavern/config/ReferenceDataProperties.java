package com.intavern.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "intavern.reference-data")
public record ReferenceDataProperties(
  boolean importEnabled,
  @NotBlank String officialWorldManifest
) {
}

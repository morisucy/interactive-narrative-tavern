package com.intavern.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "intavern.reference-data")
public record ReferenceDataProperties(
  boolean importEnabled,
  @NotEmpty List<@NotBlank String> officialWorldManifests
) {
}

package com.intavern.generation;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.NotNull;

/** Versioned generation safety knobs shared by governance requests and runtime projections. */
@JsonIgnoreProperties(ignoreUnknown = false)
public record GenerationPolicyRules(
  @NotNull @JsonDeserialize(using = StrictIntegerDeserializer.class) Integer maxProviderRequests,
  @NotNull Boolean requiresStructuredOutput
) {
  @JsonAnySetter
  public void rejectUnknownField(String field, Object value) {
    throw new IllegalArgumentException("Unsupported Generation Policy rule: " + field);
  }

}

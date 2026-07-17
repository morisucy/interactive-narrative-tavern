package com.intavern.adventure.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SubmitIntentRequest(
  @NotBlank @Size(max = 120) String commandId,
  @Min(0) int expectedVersion,
  @Size(max = 120) String choiceId,
  @Size(max = 2000) String freeText
) {
}

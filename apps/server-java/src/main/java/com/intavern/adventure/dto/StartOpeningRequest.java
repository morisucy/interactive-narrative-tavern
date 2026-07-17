package com.intavern.adventure.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record StartOpeningRequest(
  @NotBlank @Size(max = 120) String commandId,
  @Min(0) int expectedVersion
) {
}

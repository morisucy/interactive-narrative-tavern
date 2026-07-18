package com.intavern.adventure.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangeModelProfileRequest(
  @NotBlank @Size(max = 120) String modelProfileCode,
  @Min(0) int expectedVersion
) {
}

package com.intavern.world.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record WorldSafetyActionRequest(
  @Min(0) int expectedEventNo,
  @NotBlank @Pattern(regexp = "[A-Z0-9][A-Z0-9_]{1,63}") String reasonCode,
  @NotBlank @Size(max = 1000) String reason,
  @Size(max = 20) List<@Size(max = 500) String> evidence
) {
}

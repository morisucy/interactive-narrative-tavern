package com.intavern.world.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

public record WorldReviewDecisionRequest(
  @Min(0) int expectedVersion,
  @NotBlank @Size(max = 1000) String reason,
  @Size(max = 20) List<@Size(max = 500) String> evidence
) {
}

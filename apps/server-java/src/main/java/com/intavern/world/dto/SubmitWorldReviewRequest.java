package com.intavern.world.dto;

import jakarta.validation.constraints.Size;
import java.util.List;

public record SubmitWorldReviewRequest(
  @Size(max = 20) List<@Size(max = 500) String> evidence
) {
}

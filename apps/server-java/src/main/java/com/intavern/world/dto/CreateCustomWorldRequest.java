package com.intavern.world.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateCustomWorldRequest(
  @NotBlank @Size(max = 120) String commandId,
  @NotBlank @Size(min = 100, max = 100_000) String sourceText,
  @NotBlank @Size(max = 80) String modelProfileCode,
  @Size(max = 80) String worldId
) {
  public CreateCustomWorldRequest(String sourceText, String modelProfileCode, String worldId) {
    this(java.util.UUID.randomUUID().toString(), sourceText, modelProfileCode, worldId);
  }
}

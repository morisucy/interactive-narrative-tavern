package com.intavern.adventure.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Idempotent command for creating one server-derived successor Adventure. */
public record CreateLegacySuccessorRequest(
  @NotBlank @Size(max = 120) String commandId,
  @NotBlank String worldRevisionId,
  @NotBlank @Size(max = 120) String modelProfileCode,
  @Valid @NotNull CreateLegacyCharacterRequest character
) {
}

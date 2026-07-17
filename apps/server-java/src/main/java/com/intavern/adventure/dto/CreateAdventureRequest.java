package com.intavern.adventure.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateAdventureRequest(
  @NotBlank String worldRevisionId,
  @NotBlank String modelProfileCode,
  @Valid @NotNull CreateCharacterRequest character
) {
}

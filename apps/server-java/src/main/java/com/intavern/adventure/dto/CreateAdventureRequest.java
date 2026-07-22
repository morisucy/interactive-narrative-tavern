package com.intavern.adventure.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record CreateAdventureRequest(
  @Pattern(
    regexp = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"
  ) String adventureId,
  @NotBlank String worldRevisionId,
  @NotBlank String modelProfileCode,
  @Valid @NotNull CreateCharacterRequest character
) {
}

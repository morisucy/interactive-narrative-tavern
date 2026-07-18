package com.intavern.adventure.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Character identity accepted for a Legacy successor; gameplay state is always server-derived. */
public record CreateLegacyCharacterRequest(
  @NotBlank @Size(max = 80) String name,
  @NotBlank @Size(max = 80) String className,
  @Size(max = 2000) String bio,
  @Size(max = 40) String age,
  @Size(max = 40) String gender,
  @Size(max = 500) String personality,
  @Size(max = 500) String origin
) {
}

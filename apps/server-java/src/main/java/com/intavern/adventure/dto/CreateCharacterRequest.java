package com.intavern.adventure.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

public record CreateCharacterRequest(
  @NotBlank @Size(max = 80) String name,
  @NotBlank @Size(max = 80) String className,
  @Size(max = 2000) String bio,
  @Size(max = 40) String age,
  @Size(max = 40) String gender,
  @Size(max = 500) String personality,
  @Size(max = 500) String origin,
  @NotNull Map<String, Integer> attributes,
  @NotNull List<String> talentIds
) {
}

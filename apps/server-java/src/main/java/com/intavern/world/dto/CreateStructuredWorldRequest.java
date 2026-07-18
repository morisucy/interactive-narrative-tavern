package com.intavern.world.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateStructuredWorldRequest(
  @NotBlank @Size(max = 120) String commandId,
  @NotNull JsonNode manifest,
  @Size(max = 80) String worldId
) {
  public CreateStructuredWorldRequest(JsonNode manifest, String worldId) {
    this(java.util.UUID.randomUUID().toString(), manifest, worldId);
  }
}

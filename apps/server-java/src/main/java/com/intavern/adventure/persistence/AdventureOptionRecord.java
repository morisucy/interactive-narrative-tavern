package com.intavern.adventure.persistence;

public record AdventureOptionRecord(
  String worldRevisionId,
  String worldCode,
  String worldName,
  String modelProfileCode,
  String modelProfileName,
  String capabilityTier,
  String worldManifestJson
) {
}

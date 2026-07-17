package com.intavern.adventure.persistence;

import java.time.Instant;

public record AdventureRow(
  String adventureId,
  String status,
  int version,
  String worldRevisionId,
  String worldManifestJson,
  String worldCode,
  String worldName,
  String preferredModelProfileId,
  String preferredModelProfileCode,
  String snapshotJson,
  String currentAttributesJson,
  Instant createdAt,
  Instant updatedAt,
  String characterId,
  String characterName,
  String className,
  String bio,
  String age,
  String gender,
  String personality,
  String origin,
  String attributesJson,
  String talentsJson
) {
}

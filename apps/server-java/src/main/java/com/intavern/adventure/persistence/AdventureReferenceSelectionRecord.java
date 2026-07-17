package com.intavern.adventure.persistence;

public record AdventureReferenceSelectionRecord(
  String worldRevisionId,
  String worldCode,
  String worldName,
  String worldManifestJson,
  String modelProfileId,
  String modelProfileRevisionId,
  String modelProfileCode,
  String modelProfileName,
  String generationPolicyReleaseId,
  String quotaPlanRevisionId
) {
}

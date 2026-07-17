package com.intavern.adventure.persistence;

public record OpeningReferenceRecord(
  String worldRevisionId,
  String worldManifestJson,
  String modelProfileRevisionId,
  String generationPolicyReleaseId,
  String quotaPlanRevisionId
) {
}

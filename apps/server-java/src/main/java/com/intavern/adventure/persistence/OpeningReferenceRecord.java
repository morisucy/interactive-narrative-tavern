package com.intavern.adventure.persistence;

public record OpeningReferenceRecord(
  String worldRevisionId,
  String worldManifestJson,
  String modelProfileRevisionId,
  int maxTokensPerAttempt,
  String generationPolicyReleaseId,
  String quotaPlanRevisionId
) {
}

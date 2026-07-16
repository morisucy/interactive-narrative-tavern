package com.intavern.reference.persistence;

public record ActiveGenerationPolicyReleaseRecord(
  String generationPolicyId,
  String generationPolicyCode,
  String generationPolicyName,
  String releaseId,
  int releaseNo,
  String worldSchemaVersion,
  String outputContract,
  String rulesJson,
  String contentHash
) {
}

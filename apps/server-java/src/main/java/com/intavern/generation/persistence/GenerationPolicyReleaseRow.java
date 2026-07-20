package com.intavern.generation.persistence;

import java.time.Instant;

public record GenerationPolicyReleaseRow(
  String releaseId,
  String generationPolicyId,
  String policyCode,
  String policyName,
  int releaseNo,
  String lifecycle,
  String worldSchemaVersion,
  String outputContract,
  String rulesJson,
  String contentHash,
  Instant validatedAt,
  Instant activatedAt,
  Instant retiredAt,
  Instant createdAt,
  Instant updatedAt
) {
}

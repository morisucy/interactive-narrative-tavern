package com.intavern.world.persistence;

public record EligibleWorldModelRecord(
  String modelProfileRevisionId,
  String modelProfileCode,
  String generationPolicyReleaseId,
  String quotaPlanRevisionId,
  int maxTokensPerAttempt
) {
  public EligibleWorldModelRecord(String modelProfileRevisionId, String modelProfileCode) {
    this(modelProfileRevisionId, modelProfileCode, "policy", "quota", 4096);
  }
}

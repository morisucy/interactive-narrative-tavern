package com.intavern.world.persistence;

import java.time.Instant;

public record WorldGovernanceRecord(
  String worldId,
  String worldRevisionId,
  String worldCode,
  String worldName,
  String ownerAccountId,
  String visibility,
  int revisionNo,
  String lifecycle,
  String safetyAssessmentStatus,
  String reviewId,
  Integer reviewAttemptNo,
  String reviewStatus,
  Integer reviewVersion,
  String decisionReason,
  String reviewEvidenceJson,
  String safetyAction,
  Integer safetyEventNo,
  String safetyReasonCode,
  String safetyReason,
  String safetyEvidenceJson,
  String previousRevisionId,
  String previousManifestJson,
  String manifestJson,
  Instant createdAt,
  Instant updatedAt
) {
}

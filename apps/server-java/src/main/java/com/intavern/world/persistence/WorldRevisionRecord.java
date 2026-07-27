package com.intavern.world.persistence;

import java.time.Instant;

public record WorldRevisionRecord(
  String worldId,
  String worldRevisionId,
  String worldCode,
  String worldName,
  int revisionNo,
  String lifecycle,
  String safetyStatus,
  String safetyReasonCodesJson,
  String manifestJson,
  String visibility,
  String reviewId,
  String reviewStatus,
  Integer reviewAttemptNo,
  Integer reviewVersion,
  Instant createdAt
) {
}

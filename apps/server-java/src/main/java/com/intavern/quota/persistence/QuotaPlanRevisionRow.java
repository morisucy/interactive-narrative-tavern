package com.intavern.quota.persistence;

import java.time.Instant;

public record QuotaPlanRevisionRow(
  String revisionId,
  String quotaPlanId,
  String planCode,
  String planName,
  int revisionNo,
  String lifecycle,
  int dailyTurnLimit,
  int dailyTokenLimit,
  int maxCharacterCount,
  int maxActiveAdventureCount,
  boolean canUploadCustomWorld,
  String eligibleModelProfileCodesJson,
  String contentHash,
  long assignmentCount,
  Instant validatedAt,
  Instant activatedAt,
  Instant retiredAt,
  Instant createdAt,
  Instant updatedAt
) {
}

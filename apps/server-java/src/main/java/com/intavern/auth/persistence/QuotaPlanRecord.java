package com.intavern.auth.persistence;

import java.time.Instant;

public record QuotaPlanRecord(
  String quotaPlanRevisionId,
  String planCode,
  String planName,
  int dailyTurnLimit,
  int dailyTokenLimit,
  int maxCharacterCount,
  int maxActiveSessionCount,
  boolean canUploadCustomWorld,
  boolean canUsePremiumModels,
  Instant effectiveFrom,
  Instant effectiveTo
) {
}

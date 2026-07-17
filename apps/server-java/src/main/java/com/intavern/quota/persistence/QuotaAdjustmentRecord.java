package com.intavern.quota.persistence;

import java.time.Instant;

public record QuotaAdjustmentRecord(
  String adjustmentId,
  String accountId,
  String metric,
  long amount,
  String reason,
  String relatedAttemptId,
  Instant effectiveFrom,
  Instant effectiveTo,
  String actorAccountId,
  Instant createdAt
) {
}

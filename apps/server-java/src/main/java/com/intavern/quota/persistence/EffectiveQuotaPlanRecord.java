package com.intavern.quota.persistence;

import java.time.Instant;

public record EffectiveQuotaPlanRecord(
  String quotaPlanRevisionId,
  String planCode,
  String planName,
  Instant effectiveFrom,
  Instant effectiveTo
) {
}

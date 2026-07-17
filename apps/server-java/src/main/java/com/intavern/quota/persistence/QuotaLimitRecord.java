package com.intavern.quota.persistence;

public record QuotaLimitRecord(
  String metric,
  String windowUnit,
  int windowSize,
  long limitAmount
) {
}

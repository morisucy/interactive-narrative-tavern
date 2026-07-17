package com.intavern.quota;

import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import java.time.Instant;

public record AppendQuotaAdjustmentCommand(
  String accountId,
  QuotaMetric metric,
  long amount,
  String reason,
  String relatedAttemptId,
  Instant effectiveFrom,
  Instant effectiveTo,
  String actorAccountId,
  String requestId,
  Instant now
) {
  public static AppendQuotaAdjustmentCommand fromExternal(
    String accountId,
    String metric,
    long amount,
    String reason,
    String relatedAttemptId,
    Instant effectiveFrom,
    Instant effectiveTo,
    String actorAccountId,
    String requestId,
    Instant now
  ) {
    QuotaMetric parsedMetric;
    try {
      parsedMetric = QuotaMetric.valueOf(metric);
    } catch (RuntimeException exception) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    return new AppendQuotaAdjustmentCommand(
      accountId,
      parsedMetric,
      amount,
      reason,
      relatedAttemptId,
      effectiveFrom,
      effectiveTo,
      actorAccountId,
      requestId,
      now
    );
  }
}

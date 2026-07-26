package com.intavern.auth.persistence;

import java.time.Instant;

public record AccountMailDeliveryJobSummaryRow(
  Instant observedAt,
  long totalCount,
  long backlogCount,
  long dueCount,
  long scheduledRetryCount,
  long runningCount,
  long expiredLeaseCount,
  long deadLetterCount,
  long reconciliationRequiredCount,
  long completedCount,
  Instant nextAttemptAt
) {
}

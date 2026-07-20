package com.intavern.quota.persistence;

import java.time.Instant;

public record QuotaAssignmentRow(
  String assignmentId,
  String accountId,
  String quotaPlanRevisionId,
  String planCode,
  String planName,
  int revisionNo,
  String assignmentSource,
  Instant effectiveFrom,
  Instant effectiveTo,
  String assignedByAccountId,
  Instant createdAt
) {
}

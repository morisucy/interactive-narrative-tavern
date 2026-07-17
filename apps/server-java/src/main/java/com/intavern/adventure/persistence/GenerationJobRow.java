package com.intavern.adventure.persistence;

import java.time.Instant;

public record GenerationJobRow(
  String jobId,
  String attemptId,
  String status,
  String leaseOwner,
  Instant leaseExpiresAt,
  int deliveryCount,
  Instant createdAt
) {
}

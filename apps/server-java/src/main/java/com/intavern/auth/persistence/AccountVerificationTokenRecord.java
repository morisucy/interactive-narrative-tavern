package com.intavern.auth.persistence;

import java.time.Instant;

public record AccountVerificationTokenRecord(
  String id,
  String accountId,
  Instant expiresAt,
  Instant usedAt,
  Instant invalidatedAt
) {
}

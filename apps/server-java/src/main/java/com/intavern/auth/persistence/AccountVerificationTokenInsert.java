package com.intavern.auth.persistence;

import java.time.Instant;

public record AccountVerificationTokenInsert(
  String id,
  String accountId,
  String tokenHash,
  Instant expiresAt,
  Instant createdAt
) {
}

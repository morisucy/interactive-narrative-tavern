package com.intavern.auth.persistence;

import java.time.Instant;

public record VerificationMailDeliveryInsert(
  String id,
  String accountId,
  String verificationTokenId,
  Instant expiresAt,
  Instant createdAt
) {
}

package com.intavern.auth.persistence;

import java.time.Instant;

public record VerificationMailDeliveryInsert(
  String id,
  String accountId,
  String verificationTokenId,
  Instant expiresAt,
  String replacesDeliveryId,
  Instant createdAt
) {

  public VerificationMailDeliveryInsert(
    String id,
    String accountId,
    String verificationTokenId,
    Instant expiresAt,
    Instant createdAt
  ) {
    this(id, accountId, verificationTokenId, expiresAt, null, createdAt);
  }
}

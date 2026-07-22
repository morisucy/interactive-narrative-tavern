package com.intavern.auth.persistence;

import java.time.Instant;

public record PasswordResetDeliveryInsert(
  String id,
  String accountId,
  String passwordResetTokenId,
  Instant expiresAt,
  Instant createdAt
) {
}

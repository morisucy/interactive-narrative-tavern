package com.intavern.auth.persistence;

import java.time.Instant;

public record AuthSessionRecord(
  String id,
  String accountId,
  String sessionTokenHash,
  String refreshTokenHash,
  String status,
  Instant expiresAt,
  Instant accessTokenExpiresAt,
  Instant lastActiveAt,
  Instant stepUpAuthenticatedAt
) {
}

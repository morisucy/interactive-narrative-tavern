package com.intavern.auth.persistence;

import java.time.Instant;

public record AuthSessionInsert(
  String id,
  String userId,
  String sessionTokenHash,
  String refreshTokenHash,
  String ipAddress,
  String userAgent,
  String deviceInfoJson,
  Instant expiresAt,
  Instant accessTokenExpiresAt,
  Instant lastActiveAt
) {
}

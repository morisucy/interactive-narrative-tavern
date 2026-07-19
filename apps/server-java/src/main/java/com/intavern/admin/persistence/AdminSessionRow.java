package com.intavern.admin.persistence;

import java.time.Instant;

/**
 * Read projection of one Authentication Session for Player Support. Token
 * material (session/refresh hashes) is deliberately excluded so support can
 * observe and revoke sessions without ever seeing or minting credentials.
 */
public record AdminSessionRow(
  String id,
  String status,
  String ipAddress,
  String userAgent,
  String deviceInfo,
  Instant createdAt,
  Instant lastActiveAt,
  Instant expiresAt
) {
}

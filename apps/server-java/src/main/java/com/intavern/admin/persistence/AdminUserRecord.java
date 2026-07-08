package com.intavern.admin.persistence;

import java.time.Instant;

public record AdminUserRecord(
  String id,
  String email,
  String nickname,
  String role,
  Instant createdAt,
  Instant lastLoginAt
) {
}

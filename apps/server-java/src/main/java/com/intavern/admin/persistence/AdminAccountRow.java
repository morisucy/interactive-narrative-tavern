package com.intavern.admin.persistence;

import java.time.Instant;

public record AdminAccountRow(
  String accountId,
  String email,
  String nickname,
  String status,
  String roleCodes,
  Instant createdAt,
  Instant lastLoginAt
) {
}

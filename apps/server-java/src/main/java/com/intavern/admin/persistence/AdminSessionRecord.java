package com.intavern.admin.persistence;

import java.time.Instant;

public record AdminSessionRecord(
  String id,
  String userId,
  String status,
  int turnCount,
  Instant createdAt,
  Instant updatedAt,
  String worldType,
  String worldName
) {
}

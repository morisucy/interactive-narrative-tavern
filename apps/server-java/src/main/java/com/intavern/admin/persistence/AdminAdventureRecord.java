package com.intavern.admin.persistence;

import java.time.Instant;

public record AdminAdventureRecord(
  String id,
  String accountId,
  String status,
  int turnCount,
  Instant createdAt,
  Instant updatedAt,
  String worldType,
  String worldName
) {
}

package com.intavern.admin.persistence;

import java.time.Instant;

public record AdminAdventureRecord(
  String id,
  String accountId,
  String status,
  int version,
  int turnCount,
  Instant createdAt,
  Instant updatedAt,
  String worldRevisionId,
  String worldType,
  String worldName,
  String characterId,
  String characterName,
  String characterClass,
  String preferredModelProfileCode
) {
}

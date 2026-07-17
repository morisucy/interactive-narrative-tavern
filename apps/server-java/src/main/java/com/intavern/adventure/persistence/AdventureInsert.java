package com.intavern.adventure.persistence;

import java.time.Instant;

public record AdventureInsert(
  String id,
  String accountId,
  String characterId,
  String worldRevisionId,
  String preferredModelProfileId,
  String currentAttributesJson,
  String snapshotJson,
  Instant now
) {
}

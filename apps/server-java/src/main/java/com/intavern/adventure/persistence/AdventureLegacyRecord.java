package com.intavern.adventure.persistence;

import java.time.Instant;

public record AdventureLegacyRecord(
  String legacyId,
  String accountId,
  String predecessorAdventureId,
  String successorAdventureId,
  String commandId,
  String requestHash,
  int cycleNo,
  String sourceWorldRevisionId,
  String targetWorldRevisionId,
  String sourceRuleSet,
  String targetRuleSet,
  String derivedFactsJson,
  Instant createdAt
) {
}

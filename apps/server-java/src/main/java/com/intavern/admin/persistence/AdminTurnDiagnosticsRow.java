package com.intavern.admin.persistence;

import java.time.Instant;

/** Immutable Turn ledger facts exposed to Player Support without narrative or model payloads. */
public record AdminTurnDiagnosticsRow(
  String turnId,
  String generationAttemptId,
  int turnNo,
  String actionType,
  String promptVersion,
  String ruleVersion,
  boolean eventOccurred,
  Instant createdAt
) {
}

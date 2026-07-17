package com.intavern.adventure.persistence;

import java.time.Instant;

public record AdventureTurnRow(
  String turnId,
  int turnNo,
  String actionType,
  String storyText,
  String choicesJson,
  String eventJson,
  String scoreChangesJson,
  String promptVersion,
  String ruleVersion,
  String ruleFactsJson,
  Instant createdAt
) {
}

package com.intavern.adventure.persistence;

import java.time.Instant;

public record AdventureTurnInsert(
  String turnId,
  String adventureId,
  String attemptId,
  int turnNo,
  String actionType,
  String storyText,
  String choicesJson,
  String attributesBeforeJson,
  String attributesAfterJson,
  String eventJson,
  String scoreChangesJson,
  String requestTraceId,
  String rawProposalJson,
  String promptVersion,
  String ruleVersion,
  String ruleFactsJson,
  Instant now
) {
}

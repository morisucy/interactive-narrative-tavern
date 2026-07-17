package com.intavern.adventure.persistence;

import java.time.Instant;

public record OpeningTurnInsert(
  String turnId,
  String adventureId,
  String attemptId,
  int turnNo,
  String actionType,
  String storyText,
  String choicesJson,
  String attributesJson,
  String requestTraceId,
  String policyReleaseId,
  Instant now
) {
}

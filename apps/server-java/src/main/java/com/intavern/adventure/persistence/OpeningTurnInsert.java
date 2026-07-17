package com.intavern.adventure.persistence;

import java.time.Instant;

public record OpeningTurnInsert(
  String turnId,
  String adventureId,
  String attemptId,
  String storyText,
  String choicesJson,
  String attributesJson,
  String requestTraceId,
  String policyReleaseId,
  Instant now
) {
}

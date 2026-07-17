package com.intavern.adventure;

public record AdventureConflictPayload(
  String adventureId,
  String status,
  int currentVersion,
  String activeAttemptId
) {
}

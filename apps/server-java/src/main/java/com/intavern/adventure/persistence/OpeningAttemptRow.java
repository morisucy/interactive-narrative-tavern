package com.intavern.adventure.persistence;

import java.time.Instant;

public record OpeningAttemptRow(
  String attemptId,
  String adventureId,
  String accountId,
  String commandId,
  int expectedVersion,
  String kind,
  String intentType,
  String choiceId,
  String freeText,
  String status,
  String modelProfileRevisionId,
  String generationPolicyReleaseId,
  String providerModel,
  Integer promptTokens,
  Integer completionTokens,
  String failureCode,
  String failureMessage,
  String reservationId,
  String reservationStatus,
  Instant createdAt,
  Instant completedAt
) {
}

package com.intavern.adventure.persistence;

import java.time.Instant;

public record GenerationAttemptRow(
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
  String ephemeralModelProfileRevisionId,
  String generationPolicyReleaseId,
  String providerModel,
  Integer promptTokens,
  Integer completionTokens,
  String failureCode,
  String failureMessage,
  Instant cancellationRequestedAt,
  Instant cancelledAt,
  String promptSnapshot,
  String requestTraceId,
  int providerRequestCount,
  String reservationId,
  String reservationStatus,
  int reservedTokens,
  Instant createdAt,
  Instant completedAt
) {
}

package com.intavern.generation.persistence;

import java.time.Instant;

public record GenerationAttemptDiagnosticsRow(
  String attemptId,
  String adventureId,
  String accountId,
  String commandId,
  String kind,
  String status,
  int expectedVersion,
  String modelProfileRevisionId,
  String generationPolicyReleaseId,
  String providerModel,
  Integer promptTokens,
  Integer completionTokens,
  String failureCode,
  int providerRequestCount,
  Instant cancellationRequestedAt,
  Instant cancelledAt,
  String requestTraceId,
  Instant createdAt,
  Instant completedAt,
  String jobStatus,
  int deliveryCount,
  String lastErrorCode,
  String reservationStatus,
  int reservedTokens,
  Integer settledTokens,
  Instant reservationExpiresAt,
  Instant settledAt,
  Instant releasedAt,
  Integer usageTurnUnits,
  Integer usagePromptTokens,
  Integer usageCompletionTokens,
  Instant usageOccurredAt
) {
}

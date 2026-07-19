package com.intavern.admin.persistence;

import java.time.Instant;

/**
 * Diagnostic (non-raw) projection of a Generation Attempt for Player Support.
 * Deliberately excludes the prompt snapshot and provider failure message so
 * LLM raw content is never exposed through the support surface.
 */
public record AdminAttemptDiagnosticsRow(
  String attemptId,
  String kind,
  String status,
  String commandId,
  int expectedVersion,
  String modelProfileRevisionId,
  String generationPolicyReleaseId,
  String providerModel,
  Integer promptTokens,
  Integer completionTokens,
  String failureCode,
  int providerRequestCount,
  String reservationStatus,
  int reservedTokens,
  Instant cancellationRequestedAt,
  Instant cancelledAt,
  String requestTraceId,
  Instant createdAt,
  Instant completedAt
) {
}

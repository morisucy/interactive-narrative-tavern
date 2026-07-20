package com.intavern.generation.persistence;

import java.time.Instant;

public record ProviderRequestDiagnosticsRow(
  String attemptId,
  int requestNo,
  String modelProfileRevisionId,
  String providerRouteCode,
  String status,
  String providerModel,
  Integer promptTokens,
  Integer completionTokens,
  String failureCode,
  Instant startedAt,
  Instant responseReceivedAt,
  Instant completedAt,
  Instant updatedAt
) {
}

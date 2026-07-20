package com.intavern.generation.persistence;

import java.time.Instant;

public record ProviderRouteStatsRow(
  String routeCode,
  long recentRequestCount,
  long successCount,
  long failureCount,
  String lastStatus,
  String lastProviderModel,
  Instant lastUsedAt
) {
}

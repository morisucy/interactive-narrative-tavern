package com.intavern.generation.persistence;

import java.time.Instant;

public record ModelProfileRevisionRow(
  String revisionId,
  String modelProfileId,
  String profileCode,
  String profileName,
  int revisionNo,
  String lifecycle,
  String profileKind,
  String capabilityTier,
  String outputContract,
  String providerRouteCodesJson,
  int maxTokensPerAttempt,
  String contentHash,
  Instant validatedAt,
  Instant activatedAt,
  Instant retiredAt,
  Instant createdAt,
  Instant updatedAt
) {
}

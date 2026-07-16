package com.intavern.testconsole;

import java.net.URI;
import java.time.Instant;

public record EphemeralModelProfile(
  String revisionId,
  String profileKind,
  String scope,
  URI baseUrl,
  String model,
  Instant activatedAt,
  Instant expiresAt
) {
}

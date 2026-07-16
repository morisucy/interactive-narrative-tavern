package com.intavern.testconsole;

import java.time.Instant;
import java.util.Map;

public record TestScenarioActivation(
  TestScenarioCode code,
  String category,
  String scope,
  Instant activatedAt,
  Instant expiresAt,
  Map<String, String> parameters
) {
}

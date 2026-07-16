package com.intavern.testconsole;

public record EphemeralProviderProbe(
  String revisionId,
  String model,
  int providerStatus,
  long latencyMs
) {
}

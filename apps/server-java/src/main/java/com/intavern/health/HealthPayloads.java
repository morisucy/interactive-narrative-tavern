package com.intavern.health;

import com.intavern.auth.MailCapabilityHealth;

public final class HealthPayloads {

  private HealthPayloads() {
  }

  public record Liveness(
    String status,
    String service
  ) {
  }

  public record Dependency(
    String status,
    String reasonCode
  ) {
  }

  public record Readiness(
    String status,
    String service,
    Dependency database,
    Dependency redis,
    Dependency minio,
    MailCapabilityHealth.MailHealthSnapshot mail
  ) {
  }
}

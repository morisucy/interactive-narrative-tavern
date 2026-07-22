package com.intavern.health;

import com.intavern.auth.MailCapabilityHealth;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class DependencyHealthService {

  private static final String SERVICE = "interactive-narrative-tavern-java-api";
  private static final HealthPayloads.Dependency NOT_OBSERVED =
    new HealthPayloads.Dependency("UNKNOWN", "NOT_OBSERVED");

  private final JdbcTemplate jdbcTemplate;
  private final MailCapabilityHealth mailCapabilityHealth;

  public DependencyHealthService(
    JdbcTemplate jdbcTemplate,
    MailCapabilityHealth mailCapabilityHealth
  ) {
    this.jdbcTemplate = jdbcTemplate;
    this.mailCapabilityHealth = mailCapabilityHealth;
  }

  public HealthPayloads.Liveness liveness() {
    return new HealthPayloads.Liveness("UP", SERVICE);
  }

  public HealthPayloads.Readiness readiness() {
    HealthPayloads.Dependency database = checkDatabase();
    return new HealthPayloads.Readiness(
      "UP".equals(database.status()) ? "READY" : "NOT_READY",
      SERVICE,
      database,
      NOT_OBSERVED,
      NOT_OBSERVED,
      mailSnapshot()
    );
  }

  private HealthPayloads.Dependency checkDatabase() {
    try {
      Integer value = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
      return Integer.valueOf(1).equals(value)
        ? new HealthPayloads.Dependency("UP", null)
        : new HealthPayloads.Dependency("DOWN", "UNEXPECTED_RESULT");
    } catch (RuntimeException exception) {
      return new HealthPayloads.Dependency("DOWN", "CONNECTION_FAILED");
    }
  }

  private MailCapabilityHealth.MailHealthSnapshot mailSnapshot() {
    try {
      return mailCapabilityHealth.snapshot();
    } catch (RuntimeException exception) {
      return new MailCapabilityHealth.MailHealthSnapshot(
        MailCapabilityHealth.Status.UNKNOWN,
        MailCapabilityHealth.Reason.NOT_OBSERVED,
        null
      );
    }
  }
}

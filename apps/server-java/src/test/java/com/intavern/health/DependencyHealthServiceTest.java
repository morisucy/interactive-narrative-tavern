package com.intavern.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.intavern.auth.MailCapabilityHealth;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

class DependencyHealthServiceTest {

  private static final String SERVICE = "interactive-narrative-tavern-java-api";
  private static final Instant OBSERVED_AT = Instant.parse("2026-07-09T11:59:30Z");

  @Test
  void livenessDoesNotAccessJdbcOrAnyOptionalCapability() {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    MailCapabilityHealth mail = mock(MailCapabilityHealth.class);
    DependencyHealthService health = new DependencyHealthService(jdbc, mail);

    HealthPayloads.Liveness result = health.liveness();

    assertThat(result).isEqualTo(new HealthPayloads.Liveness("UP", SERVICE));
    verifyNoInteractions(jdbc, mail);
  }

  @Test
  void readinessIsReadyWhenDatabaseIsUpAndMailIsDegraded() {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    MailCapabilityHealth mail = mock(MailCapabilityHealth.class);
    MailCapabilityHealth.MailHealthSnapshot degradedMail = new MailCapabilityHealth.MailHealthSnapshot(
      MailCapabilityHealth.Status.DEGRADED,
      MailCapabilityHealth.Reason.DELIVERY_FAILED,
      OBSERVED_AT
    );
    when(jdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(1);
    when(mail.snapshot()).thenReturn(degradedMail);
    DependencyHealthService health = new DependencyHealthService(jdbc, mail);

    HealthPayloads.Readiness result = health.readiness();

    assertThat(result.status()).isEqualTo("READY");
    assertThat(result.service()).isEqualTo(SERVICE);
    assertThat(result.database()).isEqualTo(new HealthPayloads.Dependency("UP", null));
    assertThat(result.redis()).isEqualTo(new HealthPayloads.Dependency("UNKNOWN", "NOT_OBSERVED"));
    assertThat(result.minio()).isEqualTo(new HealthPayloads.Dependency("UNKNOWN", "NOT_OBSERVED"));
    assertThat(result.mail()).isEqualTo(degradedMail);
  }

  @Test
  void readinessCatchesDatabaseFailureAndStillIncludesCapabilitySnapshots() {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    MailCapabilityHealth mail = mock(MailCapabilityHealth.class);
    MailCapabilityHealth.MailHealthSnapshot unknownMail = new MailCapabilityHealth.MailHealthSnapshot(
      MailCapabilityHealth.Status.UNKNOWN,
      MailCapabilityHealth.Reason.NOT_OBSERVED,
      OBSERVED_AT
    );
    when(jdbc.queryForObject(anyString(), eq(Integer.class)))
      .thenThrow(new DataAccessResourceFailureException("database unavailable"));
    when(mail.snapshot()).thenReturn(unknownMail);
    DependencyHealthService health = new DependencyHealthService(jdbc, mail);

    HealthPayloads.Readiness result = health.readiness();

    assertThat(result.status()).isEqualTo("NOT_READY");
    assertThat(result.database()).isEqualTo(
      new HealthPayloads.Dependency("DOWN", "CONNECTION_FAILED")
    );
    assertThat(result.redis()).isEqualTo(new HealthPayloads.Dependency("UNKNOWN", "NOT_OBSERVED"));
    assertThat(result.minio()).isEqualTo(new HealthPayloads.Dependency("UNKNOWN", "NOT_OBSERVED"));
    assertThat(result.mail()).isEqualTo(unknownMail);
  }
}

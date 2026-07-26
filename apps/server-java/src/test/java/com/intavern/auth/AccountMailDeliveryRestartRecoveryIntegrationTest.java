package com.intavern.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.intavern.TavernServerApplication;
import com.intavern.auth.AuthService.RequestMeta;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Proves durable Account Mail Delivery Jobs survive a whole
 * ApplicationContext restart: work committed by a first, fully closed
 * application boot is consumed by a second independent boot that only shares
 * the PostgreSQL persistence boundary. Rebuilding runner objects inside a
 * live context does not count as restart evidence.
 */
@Testcontainers
class AccountMailDeliveryRestartRecoveryIntegrationTest {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  @Test
  void aFreshApplicationContextConsumesJobsCommittedBeforeFullShutdown() {
    List<String> deliveryIds;

    // Phase 1: an API-role boot accepts registrations and commits READY Jobs
    // without consuming them, then the whole context is closed.
    ConfigurableApplicationContext firstBoot = bootApplication(
      "intavern.runtime.role=API",
      "intavern.mail-job.runner.enabled=false"
    );
    try {
      deliveryIds = List.of(
        registerPendingDelivery(firstBoot, "restart-first"),
        registerPendingDelivery(firstBoot, "restart-second")
      );
    } finally {
      firstBoot.close();
    }
    assertThat(firstBoot.isActive()).isFalse();

    // Phase 2: a separately booted consuming context recovers the committed
    // work through its own scheduler. Mail transport is not configured, so
    // the only safe terminal outcome is the permanent dead-letter quarantine.
    ConfigurableApplicationContext secondBoot = bootApplication(
      "intavern.runtime.role=COMBINED",
      "intavern.mail-job.runner.enabled=true",
      "intavern.mail-job.runner.poll-interval-ms=200"
    );
    try {
      JdbcTemplate jdbcTemplate = secondBoot.getBean(JdbcTemplate.class);
      for (String deliveryId : deliveryIds) {
        await()
          .atMost(Duration.ofSeconds(30))
          .pollInterval(Duration.ofMillis(200))
          .untilAsserted(() -> assertThat(jobStatus(jdbcTemplate, deliveryId)).isEqualTo("DEAD_LETTER"));
        assertThat(jdbcTemplate.queryForObject(
          "SELECT \"status\" || ':' || \"failureClass\" || ':' || \"lastErrorCode\" " +
            "FROM \"AccountMailDelivery\" WHERE \"id\" = ?",
          String.class,
          deliveryId
        )).isEqualTo("PERMANENT_FAILED:PERMANENT:MAIL_NOT_CONFIGURED");
      }
    } finally {
      secondBoot.close();
    }
  }

  private ConfigurableApplicationContext bootApplication(String... roleProperties) {
    // Command-line arguments outrank application.yml so the boots can never
    // fall back to the developer's local database or the test-profile runner
    // defaults. Mail transport is pinned off so the phase-two terminal
    // outcome stays the permanent dead-letter quarantine even if the test
    // profile later configures SMTP.
    List<String> arguments = new ArrayList<>(List.of(
      "--server.port=0",
      "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
      "--spring.datasource.username=" + POSTGRES.getUsername(),
      "--spring.datasource.password=" + POSTGRES.getPassword(),
      "--intavern.mail.enabled=false",
      "--intavern.reference-data.import-enabled=false",
      "--intavern.generation-recovery.scheduling-enabled=false"
    ));
    for (String property : roleProperties) {
      arguments.add("--" + property);
    }
    return new SpringApplicationBuilder(TavernServerApplication.class)
      .run(arguments.toArray(String[]::new));
  }

  private String registerPendingDelivery(ConfigurableApplicationContext context, String label) {
    String email = label + "-" + UUID.randomUUID() + "@example.com";
    context.getBean(AuthService.class).register(
      email,
      "Password123!",
      label,
      new RequestMeta("127.0.0.1", "restart-recovery-test", Map.of())
    );
    JdbcTemplate jdbcTemplate = context.getBean(JdbcTemplate.class);
    String deliveryId = jdbcTemplate.queryForObject(
      """
        SELECT delivery."id"
        FROM "AccountMailDelivery" delivery
        JOIN "User" account ON account."id" = delivery."userId"
        WHERE account."email" = ?
        """,
      String.class,
      email
    );
    assertThat(jobStatus(jdbcTemplate, deliveryId)).isEqualTo("READY");
    return deliveryId;
  }

  private String jobStatus(JdbcTemplate jdbcTemplate, String deliveryId) {
    return jdbcTemplate.queryForObject(
      "SELECT \"status\" FROM \"AccountMailDeliveryJob\" WHERE \"deliveryId\" = ?",
      String.class,
      deliveryId
    );
  }
}

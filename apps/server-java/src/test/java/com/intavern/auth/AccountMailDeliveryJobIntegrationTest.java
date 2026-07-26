package com.intavern.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.intavern.auth.AuthService.RequestMeta;
import com.intavern.auth.persistence.AccountMailDeliveryJobRow;
import com.intavern.auth.persistence.VerificationMailDeliveryRecord;
import com.intavern.config.ControllableClock;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(properties = {
  "intavern.runtime.role=API",
  "intavern.reference-data.import-enabled=false",
  "intavern.generation-recovery.scheduling-enabled=false",
  "intavern.mail-job.runner.enabled=false",
  "intavern.mail-job.runner.max-attempts=2",
  "intavern.mail-job.runner.lease-duration-ms=1000",
  "intavern.mail-job.runner.lease-renew-interval-ms=250",
  "intavern.mail-job.runner.base-retry-delay-ms=5000",
  "intavern.mail-job.runner.max-retry-delay-ms=5000"
})
class AccountMailDeliveryJobIntegrationTest {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  @Autowired
  private AuthService authService;

  @Autowired
  private AccountVerificationMailService verificationMailService;

  @Autowired
  private AccountMailDeliveryJobService jobs;

  @Autowired
  private AccountMailDeliveryJobRunner runner;

  @Autowired
  private PasswordResetRequestProcessor passwordResetRequests;

  @Autowired
  private ControllableClock clock;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @MockBean
  private AccountMailDelivery mailDelivery;

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @BeforeEach
  void prepare() {
    clock.freeze(databaseNow());
    reset(mailDelivery);
  }

  @AfterEach
  void restoreClock() {
    clock.reset();
  }

  @Test
  void concurrentRunnersClaimAndDeliverOnePendingJobOnlyOnce() throws Exception {
    PendingDelivery pending = registerPendingDelivery("exclusive");
    CountDownLatch providerStarted = new CountDownLatch(1);
    CountDownLatch releaseProvider = new CountDownLatch(1);
    doAnswer(invocation -> {
      providerStarted.countDown();
      releaseProvider.await();
      return null;
    }).when(mailDelivery).deliver(any());

    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      Future<Boolean> first = executor.submit(
        () -> runner.runDelivery(pending.deliveryId())
      );
      await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
        assertThat(providerStarted.getCount()).isZero()
      );
      Future<Boolean> second = executor.submit(
        () -> runner.runDelivery(pending.deliveryId())
      );

      assertThat(second.get()).isFalse();
      releaseProvider.countDown();
      assertThat(first.get()).isTrue();
    } finally {
      releaseProvider.countDown();
    }

    verify(mailDelivery, times(1)).deliver(any());
    assertThat(jobs.findJob(pending.deliveryId()).status()).isEqualTo("COMPLETED");
    assertThat(latestDelivery(pending.accountId()).status()).isEqualTo("SENT");
  }

  @Test
  void newlyQueuedDeliveryRunsImmediatelyAcrossDatabaseTimestampPrecision() {
    clock.freeze(databaseNow().plusNanos(999_600));
    PendingDelivery pending = registerPendingDelivery("timestamp-precision");

    assertThat(runner.runDelivery(pending.deliveryId())).isTrue();

    assertThat(latestDelivery(pending.accountId()).status())
      .as(
        "delivery status after running at %s with persisted job time %s",
        clock.instant(),
        jobs.findJob(pending.deliveryId()).nextAttemptAt()
      )
      .isEqualTo("SENT");
    verify(mailDelivery, times(1)).deliver(any());
    assertThat(jobs.findJob(pending.deliveryId()).status()).isEqualTo("COMPLETED");
    assertThat(verificationMailService.list(pending.accountId())).hasSize(1);
  }

  @Test
  void databaseClockControlsDueClaimsAndTheNewLeaseDeadline() {
    PendingDelivery pending = registerPendingDelivery("database-clock");
    assertThat(Duration.between(
      databaseNow(),
      jobs.findJob(pending.deliveryId()).createdAt()
    ).abs()).isLessThan(Duration.ofSeconds(2));
    jdbcTemplate.update("""
      UPDATE "AccountMailDeliveryJob"
      SET "nextAttemptAt" =
        date_trunc('milliseconds', statement_timestamp())
        + INTERVAL '10 minutes'
      WHERE "deliveryId" = ?
      """, pending.deliveryId());

    clock.freeze(clock.instant().plusSeconds(31_536_000));
    assertThat(jobs.claimDelivery(
      pending.deliveryId(), "future-skewed-worker"
    )).isNull();

    jdbcTemplate.update("""
      UPDATE "AccountMailDeliveryJob"
      SET "nextAttemptAt" = "createdAt"
      WHERE "deliveryId" = ?
      """, pending.deliveryId());
    clock.freeze(Instant.EPOCH);
    AccountMailDeliveryJobClaim claim = jobs.claimDelivery(
      pending.deliveryId(), "past-skewed-worker"
    );

    assertThat(claim).isNotNull();
    AccountMailDeliveryJobRow claimed = jobs.findJob(pending.deliveryId());
    assertThat(Duration.between(claimed.updatedAt(), claimed.leaseExpiresAt()))
      .isEqualTo(Duration.ofSeconds(1));
  }

  @Test
  void heartbeatRenewsTheLeaseWhileTheProviderCallIsStillRunning() throws Exception {
    clock.reset();
    PendingDelivery pending = registerPendingDelivery("heartbeat");
    CountDownLatch providerStarted = new CountDownLatch(1);
    CountDownLatch releaseProvider = new CountDownLatch(1);
    doAnswer(invocation -> {
      providerStarted.countDown();
      releaseProvider.await();
      return null;
    }).when(mailDelivery).deliver(any());

    try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
      Future<Boolean> delivery = executor.submit(
        () -> runner.runDelivery(pending.deliveryId())
      );
      await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
        assertThat(providerStarted.getCount()).isZero()
      );
      Instant initialExpiry = jobs.findJob(pending.deliveryId()).leaseExpiresAt();
      await().atMost(Duration.ofSeconds(3)).untilAsserted(() ->
        assertThat(jobs.findJob(pending.deliveryId()).leaseExpiresAt()).isAfter(initialExpiry)
      );
      releaseProvider.countDown();
      assertThat(delivery.get()).isTrue();
    } finally {
      releaseProvider.countDown();
    }

    assertThat(jobs.findJob(pending.deliveryId()).status()).isEqualTo("COMPLETED");
  }

  @Test
  void expiredLeaseBeforeProviderStartCanBeReclaimedAndFencesTheStaleOwner() {
    PendingDelivery pending = registerPendingDelivery("pre-provider-crash");
    AccountMailDeliveryJobClaim stale = jobs.claimDelivery(
      pending.deliveryId(), "worker-stale"
    );
    assertThat(stale).isNotNull();

    jdbcTemplate.update("""
      UPDATE "AccountMailDeliveryJob"
      SET "createdAt" =
            date_trunc('milliseconds', statement_timestamp())
            - INTERVAL '2 seconds',
          "updatedAt" =
            date_trunc('milliseconds', statement_timestamp())
            - INTERVAL '2 seconds',
          "leaseExpiresAt" =
            date_trunc('milliseconds', statement_timestamp())
            - INTERVAL '1 second'
      WHERE "deliveryId" = ?
      """, pending.deliveryId());
    AccountMailDeliveryJobClaim replacement = jobs.claimDelivery(
      pending.deliveryId(), "worker-replacement"
    );

    assertThat(replacement).isNotNull();
    assertThat(replacement.fenceToken()).isEqualTo(stale.fenceToken() + 1);
    assertThatThrownBy(() -> jobs.markSent(stale))
      .isInstanceOf(AccountMailDeliveryLeaseLostException.class);
    AccountMailDeliveryJobRow row = jobs.findJob(pending.deliveryId());
    assertThat(row.status()).isEqualTo("RUNNING");
    assertThat(row.leaseOwner()).isEqualTo("worker-replacement");
    assertThat(row.claimCount()).isEqualTo(2);
  }

  @Test
  void expiredLeaseAfterProviderStartRequiresReconciliationAndCannotRedeliver() {
    PendingDelivery pending = registerPendingDelivery("post-provider-crash");
    AccountMailDeliveryJobClaim claim = jobs.claimDelivery(
      pending.deliveryId(), "worker-uncertain"
    );
    jobs.prepareProviderCall(claim, clock.instant());

    jdbcTemplate.update("""
      UPDATE "AccountMailDeliveryJob"
      SET "createdAt" =
            date_trunc('milliseconds', statement_timestamp())
            - INTERVAL '3 seconds',
          "providerStartedAt" =
            date_trunc('milliseconds', statement_timestamp())
            - INTERVAL '2 seconds',
          "updatedAt" =
            date_trunc('milliseconds', statement_timestamp())
            - INTERVAL '2 seconds',
          "leaseExpiresAt" =
            date_trunc('milliseconds', statement_timestamp())
            - INTERVAL '1 second'
      WHERE "deliveryId" = ?
      """, pending.deliveryId());
    assertThat(jobs.quarantineOneExpiredProviderCall()).isTrue();
    assertThat(jobs.findJob(pending.deliveryId()).status()).isEqualTo("RECONCILIATION_REQUIRED");
    assertThat(latestDelivery(pending.accountId()).status()).isEqualTo("DELIVERY_INDETERMINATE");
    assertThat(runner.runDelivery(pending.deliveryId())).isFalse();
    assertThat(payloadCount(pending.deliveryId())).isZero();
    verify(mailDelivery, times(0)).deliver(any());
  }

  @Test
  void transientFailureRetriesAfterBackoffAndThenCompletes() {
    PendingDelivery pending = registerPendingDelivery("transient-success");
    doThrow(new MailDeliveryFailure(
      MailDeliveryFailureClass.TRANSIENT, "SMTP_CONNECTIVITY_FAILURE"
    )).doNothing().when(mailDelivery).deliver(any());

    assertThat(runner.runDelivery(pending.deliveryId())).isTrue();
    AccountMailDeliveryJobRow retry = jobs.findJob(pending.deliveryId());
    assertThat(retry.status()).isEqualTo("READY");
    assertThat(retry.lastFailureClass()).isEqualTo(MailDeliveryFailureClass.TRANSIENT);
    assertThat(latestDelivery(pending.accountId()).status()).isEqualTo("PENDING");
    assertThat(runner.runDelivery(pending.deliveryId())).isFalse();

    makeJobDue(pending.deliveryId());
    assertThat(runner.runDelivery(pending.deliveryId())).isTrue();
    assertThat(jobs.findJob(pending.deliveryId()).status()).isEqualTo("COMPLETED");
    assertThat(latestDelivery(pending.accountId()).status()).isEqualTo("SENT");
    assertThat(latestDelivery(pending.accountId()).attemptCount()).isEqualTo(2);
    assertThat(payloadCount(pending.deliveryId())).isZero();
    verify(mailDelivery, times(2)).deliver(any());
  }

  @Test
  void applicationClockSkewCannotForceTransientFailureToDeadLetter() {
    PendingDelivery pending = registerPendingDelivery("retry-database-clock");
    doAnswer(invocation -> {
      clock.freeze(clock.instant().plusSeconds(31_536_000));
      throw new MailDeliveryFailure(
        MailDeliveryFailureClass.TRANSIENT, "SMTP_CONNECTIVITY_FAILURE"
      );
    }).when(mailDelivery).deliver(any());
    Instant beforeFailure = databaseNow();

    assertThat(runner.runDelivery(pending.deliveryId())).isTrue();

    AccountMailDeliveryJobRow retry = jobs.findJob(pending.deliveryId());
    Instant afterFailure = databaseNow();
    assertThat(retry.status()).isEqualTo("READY");
    assertThat(retry.nextAttemptAt())
      .isBetween(beforeFailure.plusSeconds(5), afterFailure.plusSeconds(5));
    assertThat(latestDelivery(pending.accountId()).status()).isEqualTo("PENDING");
    verify(mailDelivery, times(1)).deliver(any());
  }

  @Test
  void exhaustedTransientFailureDeadLettersWithoutAnotherProviderCall() {
    PendingDelivery pending = registerPendingDelivery("transient-exhausted");
    doThrow(new MailDeliveryFailure(
      MailDeliveryFailureClass.TRANSIENT, "SMTP_TRANSIENT_REJECTION"
    )).when(mailDelivery).deliver(any());

    assertThat(runner.runDelivery(pending.deliveryId())).isTrue();
    makeJobDue(pending.deliveryId());
    assertThat(runner.runDelivery(pending.deliveryId())).isTrue();
    assertThat(runner.runDelivery(pending.deliveryId())).isFalse();

    AccountMailDeliveryJobRow job = jobs.findJob(pending.deliveryId());
    assertThat(job.status()).isEqualTo("DEAD_LETTER");
    assertThat(job.lastFailureClass()).isEqualTo(MailDeliveryFailureClass.TRANSIENT);
    assertThat(latestDelivery(pending.accountId()).status()).isEqualTo("RETRYABLE_FAILED");
    assertThat(deliveryTerminalReason(pending.deliveryId())).isEqualTo("MAIL_RETRY_EXHAUSTED");
    verify(mailDelivery, times(2)).deliver(any());
  }

  @Test
  void permanentFailureDeadLettersOnTheFirstAttempt() {
    PendingDelivery pending = registerPendingDelivery("permanent");
    doThrow(new MailDeliveryFailure(
      MailDeliveryFailureClass.PERMANENT, "SMTP_RECIPIENT_REJECTED"
    )).when(mailDelivery).deliver(any());

    assertThat(runner.runDelivery(pending.deliveryId())).isTrue();

    assertThat(jobs.findJob(pending.deliveryId()).status()).isEqualTo("DEAD_LETTER");
    assertThat(latestDelivery(pending.accountId()).status()).isEqualTo("PERMANENT_FAILED");
    assertThat(payloadCount(pending.deliveryId())).isZero();
    verify(mailDelivery, times(1)).deliver(any());
  }

  @Test
  void indeterminateFailureRequiresReconciliationAndIsNeverAutomaticallyRetried() {
    PendingDelivery pending = registerPendingDelivery("indeterminate");
    doThrow(new MailDeliveryFailure(
      MailDeliveryFailureClass.INDETERMINATE, "SMTP_DELIVERY_INDETERMINATE"
    )).when(mailDelivery).deliver(any());

    assertThat(runner.runDelivery(pending.deliveryId())).isTrue();
    clock.freeze(clock.instant().plusSeconds(60));
    assertThat(runner.runDelivery(pending.deliveryId())).isFalse();

    assertThat(jobs.findJob(pending.deliveryId()).status()).isEqualTo("RECONCILIATION_REQUIRED");
    assertThat(latestDelivery(pending.accountId()).status()).isEqualTo("DELIVERY_INDETERMINATE");
    assertThat(payloadCount(pending.deliveryId())).isZero();
    verify(mailDelivery, times(1)).deliver(any());
  }

  @Test
  void expiredVerificationTokenIsAtomicallyReplacedBeforeAnyProviderCall() {
    PendingDelivery pending = registerPendingDelivery("expired");
    clock.freeze(clock.instant().plusSeconds(1_801));

    assertThat(runner.runDelivery(pending.deliveryId())).isTrue();

    assertThat(jobs.findJob(pending.deliveryId()).status()).isEqualTo("DEAD_LETTER");
    assertThat(deliveryStatus(pending.deliveryId())).isEqualTo("SUPERSEDED");
    assertThat(deliveryTerminalReason(pending.deliveryId()))
      .isEqualTo("MAIL_RECOVERY_TOKEN_UNAVAILABLE");
    VerificationMailDeliveryRecord successor = latestDelivery(pending.accountId());
    assertThat(successor.deliveryId()).isNotEqualTo(pending.deliveryId());
    assertThat(successor.status()).isEqualTo("PENDING");
    assertThat(replacedDeliveryId(successor.deliveryId())).isEqualTo(pending.deliveryId());
    assertThat(jobs.findJob(successor.deliveryId()).status()).isEqualTo("READY");
    assertThat(payloadCount(pending.deliveryId())).isZero();
    assertThat(payloadCount(successor.deliveryId())).isOne();
    verify(mailDelivery, times(0)).deliver(any());

    assertThat(runner.runDelivery(successor.deliveryId())).isTrue();
    assertThat(latestDelivery(pending.accountId()).status()).isEqualTo("SENT");
    verify(mailDelivery, times(1)).deliver(any());
  }

  @Test
  void corruptVerificationPayloadIsAtomicallyReplacedWithoutCallingTheProvider() {
    PendingDelivery pending = registerPendingDelivery("corrupt-payload");
    jdbcTemplate.update(
      "UPDATE \"AccountMailDeliveryPayload\" SET \"ciphertext\" = ? WHERE \"deliveryId\" = ?",
      new byte[16],
      pending.deliveryId()
    );
    clock.freeze(clock.instant().plusMillis(1));

    assertThat(runner.runDelivery(pending.deliveryId())).isTrue();

    VerificationMailDeliveryRecord successor = latestDelivery(pending.accountId());
    assertThat(deliveryStatus(pending.deliveryId())).isEqualTo("SUPERSEDED");
    assertThat(deliveryTerminalReason(pending.deliveryId()))
      .isEqualTo("MAIL_RECOVERY_PAYLOAD_UNAVAILABLE");
    assertThat(successor.deliveryId()).isNotEqualTo(pending.deliveryId());
    assertThat(replacedDeliveryId(successor.deliveryId())).isEqualTo(pending.deliveryId());
    assertThat(jobs.findJob(successor.deliveryId()).status()).isEqualTo("READY");
    verify(mailDelivery, times(0)).deliver(any());
  }

  @Test
  void expiredPasswordResetTokenDeadLettersAndIsNeverAutomaticallyExtended() {
    String accountId = insertActiveAccount("expired-reset");
    String email = jdbcTemplate.queryForObject(
      "SELECT \"email\" FROM \"User\" WHERE \"id\" = ?",
      String.class,
      accountId
    );
    passwordResetRequests.process(email, "request-expired-reset");
    String deliveryId = jdbcTemplate.queryForObject("""
      SELECT "id"
      FROM "AccountMailDelivery"
      WHERE "userId" = ? AND "kind" = 'PASSWORD_RESET'
      """, String.class, accountId);
    clock.freeze(clock.instant().plusSeconds(1_801));

    assertThat(runner.runDelivery(deliveryId)).isTrue();

    assertThat(deliveryStatus(deliveryId)).isEqualTo("PERMANENT_FAILED");
    assertThat(deliveryTerminalReason(deliveryId))
      .isEqualTo("MAIL_RECOVERY_TOKEN_UNAVAILABLE");
    assertThat(jdbcTemplate.queryForObject("""
      SELECT COUNT(*)
      FROM "AccountMailDelivery"
      WHERE "userId" = ? AND "kind" = 'PASSWORD_RESET'
      """, Integer.class, accountId)).isOne();
    verify(mailDelivery, times(0)).deliver(any());
  }

  private PendingDelivery registerPendingDelivery(String label) {
    String email = label + "-" + UUID.randomUUID() + "@example.com";
    authService.register(
      email,
      "Password123!",
      label,
      new RequestMeta("127.0.0.1", "integration-test", Map.of())
    );
    String accountId = jdbcTemplate.queryForObject(
      "SELECT \"id\" FROM \"User\" WHERE \"email\" = ?",
      String.class,
      email
    );
    VerificationMailDeliveryRecord delivery = latestDelivery(accountId);
    assertThat(jobs.findJob(delivery.deliveryId()).status()).isEqualTo("READY");
    assertThat(payloadCount(delivery.deliveryId())).isOne();
    return new PendingDelivery(accountId, delivery.deliveryId());
  }

  private String insertActiveAccount(String label) {
    String accountId = UUID.randomUUID().toString();
    String email = label + "-" + accountId + "@example.com";
    jdbcTemplate.update("""
      INSERT INTO "User" (
        "id", "email", "nickname", "passwordHash", "role", "status", "registerSource",
        "emailVerifiedAt", "createdAt", "updatedAt"
      ) VALUES (?, ?, ?, 'password-hash', 'USER', 'ACTIVE', 'LOCAL', ?, ?, ?)
      """,
      accountId,
      email,
      label,
      Timestamp.from(clock.instant()),
      Timestamp.from(clock.instant()),
      Timestamp.from(clock.instant())
    );
    return accountId;
  }

  private VerificationMailDeliveryRecord latestDelivery(String accountId) {
    return verificationMailService.list(accountId).getFirst();
  }

  private int payloadCount(String deliveryId) {
    return jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AccountMailDeliveryPayload\" WHERE \"deliveryId\" = ?",
      Integer.class,
      deliveryId
    );
  }

  private void makeJobDue(String deliveryId) {
    jdbcTemplate.update("""
      UPDATE "AccountMailDeliveryJob"
      SET "nextAttemptAt" = "createdAt"
      WHERE "deliveryId" = ?
      """, deliveryId);
  }

  private Instant databaseNow() {
    return jdbcTemplate.queryForObject(
      "SELECT date_trunc('milliseconds', statement_timestamp())",
      OffsetDateTime.class
    ).toInstant();
  }

  private String deliveryTerminalReason(String deliveryId) {
    return jdbcTemplate.queryForObject(
      "SELECT \"terminalReasonCode\" FROM \"AccountMailDelivery\" WHERE \"id\" = ?",
      String.class,
      deliveryId
    );
  }

  private String deliveryStatus(String deliveryId) {
    return jdbcTemplate.queryForObject(
      "SELECT \"status\" FROM \"AccountMailDelivery\" WHERE \"id\" = ?",
      String.class,
      deliveryId
    );
  }

  private String replacedDeliveryId(String deliveryId) {
    return jdbcTemplate.queryForObject(
      "SELECT \"replacesDeliveryId\" FROM \"AccountMailDelivery\" WHERE \"id\" = ?",
      String.class,
      deliveryId
    );
  }

  private record PendingDelivery(String accountId, String deliveryId) {
  }
}

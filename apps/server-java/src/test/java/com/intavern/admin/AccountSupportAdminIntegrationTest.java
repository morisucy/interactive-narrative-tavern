package com.intavern.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.auth.AccountMailDeliveryJobRunner;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Player Support account lifecycle on PostgreSQL: a permission-gated disable
 * command revokes active Authentication Sessions and blocks login, restore
 * re-activates, both are audited, accounts without the permission are denied,
 * and an operator cannot disable their own Account.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AccountSupportAdminIntegrationTest {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  private static final ObjectMapper JSON = new ObjectMapper();

  @LocalServerPort
  private int port;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @Autowired
  private AccountMailDeliveryJobRunner mailJobRunner;

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("intavern.test-console.enabled", () -> "true");
    registry.add("intavern.fixtures.enabled", () -> "true");
  }

  @Test
  void disableRevokesSessionsAndBlocksLoginThenRestoreReenables() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    String targetId = accountIdByEmail("tester@example.com");

    // The target has an active session before the disable command.
    String targetToken = login("tester@example.com", "Tester123456!");
    assertThat(get("/api/v1/account/me", targetToken).statusCode()).isEqualTo(200);

    HttpResponse<String> disabled = post(
      "/api/v1/admin/accounts/" + targetId + "/disable",
      adminToken,
      "{\"reason\":\"verified abuse report INTAVERN-1\"}"
    );
    assertThat(disabled.statusCode()).as(disabled.body()).isEqualTo(200);
    assertThat(data(disabled).path("status").asText()).isEqualTo("DISABLED");

    // The pre-existing session is revoked and re-login is refused.
    assertThat(get("/api/v1/account/me", targetToken).statusCode()).isEqualTo(401);
    assertThat(loginRaw("tester@example.com", "Tester123456!").statusCode()).isEqualTo(403);

    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AuditLog\" WHERE \"action\" = 'ACCOUNT_DISABLED' AND \"targetId\" = ?",
      Integer.class, targetId
    )).isEqualTo(1);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AuthSession\" WHERE \"userId\" = ? AND \"status\" = 'ACTIVE'",
      Integer.class, targetId
    )).isZero();

    HttpResponse<String> restored = post(
      "/api/v1/admin/accounts/" + targetId + "/restore",
      adminToken,
      "{\"reason\":\"appeal upheld INTAVERN-1\"}"
    );
    assertThat(restored.statusCode()).as(restored.body()).isEqualTo(200);
    assertThat(data(restored).path("status").asText()).isEqualTo("ACTIVE");
    assertThat(loginRaw("tester@example.com", "Tester123456!").statusCode()).isEqualTo(200);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AuditLog\" WHERE \"action\" = 'ACCOUNT_RESTORED' AND \"targetId\" = ?",
      Integer.class, targetId
    )).isEqualTo(1);
  }

  @Test
  void deniesTheCommandForAccountsWithoutTheSupportPermission() throws Exception {
    String playerToken = login("user@example.com", "User123456!");
    String targetId = accountIdByEmail("tester@example.com");

    HttpResponse<String> denied = post(
      "/api/v1/admin/accounts/" + targetId + "/disable",
      playerToken,
      "{\"reason\":\"should be forbidden\"}"
    );

    assertThat(denied.statusCode()).isEqualTo(403);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"status\"::text FROM \"User\" WHERE \"id\" = ?",
      String.class, targetId
    )).isEqualTo("ACTIVE");
  }

  @Test
  void refusesToDisableTheActingOperatorsOwnAccount() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    String adminId = accountIdByEmail("admin@example.com");

    HttpResponse<String> selfDisable = post(
      "/api/v1/admin/accounts/" + adminId + "/disable",
      adminToken,
      "{\"reason\":\"should be blocked\"}"
    );

    assertThat(selfDisable.statusCode()).isEqualTo(403);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"status\"::text FROM \"User\" WHERE \"id\" = ?",
      String.class, adminId
    )).isEqualTo("ACTIVE");
  }

  @Test
  void rejectsABlankReason() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    String targetId = accountIdByEmail("tester@example.com");

    HttpResponse<String> blank = post(
      "/api/v1/admin/accounts/" + targetId + "/disable",
      adminToken,
      "{\"reason\":\"   \"}"
    );

    assertThat(blank.statusCode()).isEqualTo(400);
  }

  @Test
  void refusesToOverwriteVerificationBanOrActiveStates() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    String targetId = accountIdByEmail("tester@example.com");

    for (String protectedStatus : new String[] {"PENDING_VERIFICATION", "BANNED"}) {
      jdbcTemplate.update(
        "UPDATE \"User\" SET \"status\" = ?::\"UserStatus\" WHERE \"id\" = ?",
        protectedStatus,
        targetId
      );

      assertThat(post(
        "/api/v1/admin/accounts/" + targetId + "/disable",
        adminToken,
        "{\"reason\":\"must preserve the current account state\"}"
      ).statusCode()).isEqualTo(409);
      assertThat(post(
        "/api/v1/admin/accounts/" + targetId + "/restore",
        adminToken,
        "{\"reason\":\"must not bypass verification or ban\"}"
      ).statusCode()).isEqualTo(409);
      assertThat(jdbcTemplate.queryForObject(
        "SELECT \"status\"::text FROM \"User\" WHERE \"id\" = ?",
        String.class,
        targetId
      )).isEqualTo(protectedStatus);
    }

    jdbcTemplate.update(
      "UPDATE \"User\" SET \"status\" = 'ACTIVE' WHERE \"id\" = ?",
      targetId
    );
    assertThat(post(
      "/api/v1/admin/accounts/" + targetId + "/restore",
      adminToken,
      "{\"reason\":\"only disabled accounts can be restored\"}"
    ).statusCode()).isEqualTo(409);
  }

  @Test
  void supportCanInspectAndResendVerificationWithoutForcingAccountActivation() throws Exception {
    String email = "support-resend@example.com";
    HttpResponse<String> registration = post(
      "/api/v1/auth/register",
      null,
      "{\"email\":\"" + email + "\",\"password\":\"SupportResend123456!\",\"nickname\":\"resend\"}"
    );
    assertThat(registration.statusCode()).as(registration.body()).isEqualTo(200);
    String accountId = accountIdByEmail(email);
    jdbcTemplate.update(
      "UPDATE \"AccountMailDelivery\" SET \"createdAt\" = CURRENT_TIMESTAMP - INTERVAL '2 minutes' " +
        "WHERE \"userId\" = ?",
      accountId
    );

    String adminToken = login("admin@example.com", "Admin123456!");
    HttpResponse<String> resent = post(
      "/api/v1/admin/accounts/" + accountId + "/verification-deliveries",
      adminToken,
      "{\"reason\":\"owner requested a new verification link\"}"
    );

    assertThat(resent.statusCode()).as(resent.body()).isEqualTo(200);
    assertThat(data(resent).path("status").asText()).isEqualTo("QUEUED");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AccountVerificationToken\" WHERE \"userId\" = ? AND \"invalidatedAt\" IS NOT NULL",
      Integer.class, accountId
    )).isEqualTo(1);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AccountVerificationToken\" WHERE \"userId\" = ? AND \"invalidatedAt\" IS NULL",
      Integer.class, accountId
    )).isEqualTo(1);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"status\"::text FROM \"User\" WHERE \"id\" = ?", String.class, accountId
    )).isEqualTo("PENDING_VERIFICATION");

    String resentDeliveryId = data(resent).path("deliveryId").asText();
    assertThat(resentDeliveryId).isNotBlank();
    assertThat(mailJobRunner.runDelivery(resentDeliveryId)).isTrue();
    HttpResponse<String> deliveries = get(
      "/api/v1/admin/accounts/" + accountId + "/verification-deliveries",
      adminToken
    );
    assertThat(deliveries.statusCode()).as(deliveries.body()).isEqualTo(200);
    assertThat(data(deliveries).get(0).path("status").asText()).isEqualTo("PERMANENT_FAILED");
    assertThat(data(deliveries).get(0).path("failureClass").asText()).isEqualTo("PERMANENT");
    assertThat(data(deliveries).get(0).path("lastErrorCode").asText()).isEqualTo("MAIL_NOT_CONFIGURED");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AuditLog\" WHERE \"action\" = 'ACCOUNT_VERIFICATION_DELIVERY_RESENT' " +
        "AND \"targetId\" = ?",
      Integer.class, accountId
    )).isEqualTo(1);
  }

  @Test
  void supportResendCannotBypassIndeterminateVerificationReconciliation() throws Exception {
    ReconciliationFixture fixture = indeterminateVerification(
      "support-resend-indeterminate@example.com",
      "SupportResendIndeterminate123456!",
      "resend-indeterminate"
    );
    jdbcTemplate.update(
      "UPDATE \"AccountMailDelivery\" SET \"createdAt\" = CURRENT_TIMESTAMP - INTERVAL '2 minutes' " +
        "WHERE \"id\" = ?",
      fixture.deliveryId()
    );
    String tokenId = jdbcTemplate.queryForObject(
      "SELECT \"tokenReferenceId\" FROM \"AccountMailDelivery\" WHERE \"id\" = ?",
      String.class,
      fixture.deliveryId()
    );
    int deliveryCountBefore = jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AccountMailDelivery\" WHERE \"userId\" = ?",
      Integer.class,
      fixture.accountId()
    );
    int jobCountBefore = jdbcTemplate.queryForObject(
      """
        SELECT COUNT(*)
        FROM "AccountMailDeliveryJob" job
        JOIN "AccountMailDelivery" delivery ON delivery."id" = job."deliveryId"
        WHERE delivery."userId" = ?
        """,
      Integer.class,
      fixture.accountId()
    );
    int tokenCountBefore = jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AccountVerificationToken\" WHERE \"userId\" = ?",
      Integer.class,
      fixture.accountId()
    );
    int auditCountBefore = jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AuditLog\" WHERE \"action\" = 'ACCOUNT_VERIFICATION_DELIVERY_RESENT' " +
        "AND \"targetId\" = ?",
      Integer.class,
      fixture.accountId()
    );

    HttpResponse<String> blocked = post(
      "/api/v1/admin/accounts/" + fixture.accountId() + "/verification-deliveries",
      fixture.adminToken(),
      "{\"reason\":\"an unknown SMTP outcome must be reconciled before redelivery\"}"
    );

    assertAll(
      () -> assertThat(blocked.statusCode()).as(blocked.body()).isEqualTo(409),
      () -> assertThat(JSON.readTree(blocked.body()).path("code").asText()).isEqualTo("CONFLICT"),
      () -> assertDeliveryAndJobState(
        fixture.deliveryId(),
        "DELIVERY_INDETERMINATE",
        "RECONCILIATION_REQUIRED"
      ),
      () -> assertThat(jdbcTemplate.queryForObject(
        "SELECT \"invalidatedAt\" IS NULL FROM \"AccountVerificationToken\" WHERE \"id\" = ?",
        Boolean.class,
        tokenId
      )).isTrue(),
      () -> assertThat(jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM \"AccountMailDelivery\" WHERE \"userId\" = ?",
        Integer.class,
        fixture.accountId()
      )).isEqualTo(deliveryCountBefore),
      () -> assertThat(jdbcTemplate.queryForObject(
        """
          SELECT COUNT(*)
          FROM "AccountMailDeliveryJob" job
          JOIN "AccountMailDelivery" delivery ON delivery."id" = job."deliveryId"
          WHERE delivery."userId" = ?
          """,
        Integer.class,
        fixture.accountId()
      )).isEqualTo(jobCountBefore),
      () -> assertThat(jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM \"AccountVerificationToken\" WHERE \"userId\" = ?",
        Integer.class,
        fixture.accountId()
      )).isEqualTo(tokenCountBefore),
      () -> assertThat(jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM \"AuditLog\" WHERE \"action\" = 'ACCOUNT_VERIFICATION_DELIVERY_RESENT' " +
          "AND \"targetId\" = ?",
        Integer.class,
        fixture.accountId()
      )).isEqualTo(auditCountBefore),
      () -> assertReconciliationArtifacts(fixture.accountId(), fixture.deliveryId(), 0)
    );
  }

  @Test
  void confirmedNotSentRejectsAnIndeterminateVerificationThatIsNoLongerLatest() throws Exception {
    String email = "support-reconcile-not-latest@example.com";
    HttpResponse<String> registration = post(
      "/api/v1/auth/register",
      null,
      "{\"email\":\"" + email + "\",\"password\":\"SupportNotLatest123456!\",\"nickname\":\"not-latest\"}"
    );
    assertThat(registration.statusCode()).as(registration.body()).isEqualTo(200);
    String accountId = accountIdByEmail(email);
    String adminToken = login("admin@example.com", "Admin123456!");
    JsonNode initialDeliveries = data(get(
      "/api/v1/admin/accounts/" + accountId + "/mail-deliveries",
      adminToken
    ));
    String targetDeliveryId = initialDeliveries.get(0).path("deliveryId").asText();
    String targetTokenId = jdbcTemplate.queryForObject(
      "SELECT \"tokenReferenceId\" FROM \"AccountMailDelivery\" WHERE \"id\" = ?",
      String.class,
      targetDeliveryId
    );
    jdbcTemplate.update(
      "UPDATE \"AccountMailDelivery\" SET \"createdAt\" = CURRENT_TIMESTAMP - INTERVAL '2 minutes' " +
        "WHERE \"id\" = ?",
      targetDeliveryId
    );

    HttpResponse<String> resent = post(
      "/api/v1/admin/accounts/" + accountId + "/verification-deliveries",
      adminToken,
      "{\"reason\":\"create a newer verification Delivery before the old provider outcome becomes unknown\"}"
    );
    assertThat(resent.statusCode()).as(resent.body()).isEqualTo(200);
    String latestDeliveryId = data(resent).path("deliveryId").asText();
    assertThat(latestDeliveryId).isNotBlank().isNotEqualTo(targetDeliveryId);
    String latestTokenId = jdbcTemplate.queryForObject(
      "SELECT \"tokenReferenceId\" FROM \"AccountMailDelivery\" WHERE \"id\" = ?",
      String.class,
      latestDeliveryId
    );

    // Keep the one-live-token invariant while restoring only the old token needed
    // to exercise its already-persisted Job.
    assertThat(jdbcTemplate.update(
      "UPDATE \"AccountVerificationToken\" SET \"invalidatedAt\" = CURRENT_TIMESTAMP WHERE \"id\" = ?",
      latestTokenId
    )).isEqualTo(1);
    assertThat(jdbcTemplate.update(
      "UPDATE \"AccountVerificationToken\" SET \"invalidatedAt\" = NULL WHERE \"id\" = ?",
      targetTokenId
    )).isEqualTo(1);
    activateMailIndeterminate(adminToken, accountId);
    assertThat(mailJobRunner.runDelivery(targetDeliveryId)).isTrue();
    assertDeliveryAndJobState(
      targetDeliveryId,
      "DELIVERY_INDETERMINATE",
      "RECONCILIATION_REQUIRED"
    );

    String targetStateBefore = mailDeliveryAndJobState(targetDeliveryId);
    String latestStateBefore = mailDeliveryAndJobState(latestDeliveryId);
    int deliveryCountBefore = accountMailDeliveryCount(accountId);
    int jobCountBefore = accountMailJobCount(accountId);
    int tokenCountBefore = verificationTokenCount(accountId);
    boolean targetTokenActiveBefore = verificationTokenIsActive(targetTokenId);
    boolean latestTokenActiveBefore = verificationTokenIsActive(latestTokenId);

    HttpResponse<String> rejected = post(
      "/api/v1/admin/accounts/" + accountId + "/mail-deliveries/" +
        targetDeliveryId + "/reconciliation",
      adminToken,
      """
        {
          "decision":"CONFIRMED_NOT_SENT",
          "evidenceSource":"PROVIDER_CONSOLE",
          "evidenceReference":"provider ticket MAIL-1008",
          "reason":"an older unknown Delivery cannot adopt an unrelated newer Delivery as its successor"
        }
        """
    );

    assertAll(
      () -> assertThat(rejected.statusCode()).as(rejected.body()).isEqualTo(409),
      () -> assertThat(JSON.readTree(rejected.body()).path("code").asText()).isEqualTo("CONFLICT"),
      () -> assertThat(mailDeliveryAndJobState(targetDeliveryId)).isEqualTo(targetStateBefore),
      () -> assertThat(mailDeliveryAndJobState(latestDeliveryId)).isEqualTo(latestStateBefore),
      () -> assertThat(verificationTokenIsActive(targetTokenId)).isEqualTo(targetTokenActiveBefore),
      () -> assertThat(verificationTokenIsActive(latestTokenId)).isEqualTo(latestTokenActiveBefore),
      () -> assertThat(accountMailDeliveryCount(accountId)).isEqualTo(deliveryCountBefore),
      () -> assertThat(accountMailJobCount(accountId)).isEqualTo(jobCountBefore),
      () -> assertThat(verificationTokenCount(accountId)).isEqualTo(tokenCountBefore),
      () -> assertReconciliationArtifacts(accountId, targetDeliveryId, 0)
    );
  }

  @Test
  void supportCanConfirmAnIndeterminateVerificationWasSentExactlyOnce() throws Exception {
    String email = "support-reconcile-sent@example.com";
    HttpResponse<String> registration = post(
      "/api/v1/auth/register",
      null,
      "{\"email\":\"" + email + "\",\"password\":\"SupportReconcile123456!\",\"nickname\":\"reconcile-sent\"}"
    );
    assertThat(registration.statusCode()).as(registration.body()).isEqualTo(200);
    String accountId = accountIdByEmail(email);
    String adminToken = login("admin@example.com", "Admin123456!");
    activateMailIndeterminate(adminToken, accountId);
    String deliveryId = data(get(
      "/api/v1/admin/accounts/" + accountId + "/verification-deliveries",
      adminToken
    )).get(0).path("deliveryId").asText();
    assertThat(mailJobRunner.runDelivery(deliveryId)).isTrue();
    JsonNode required = data(get(
      "/api/v1/admin/operations/account-mail-jobs/reconciliation-required",
      adminToken
    ));
    assertThat(required).anySatisfy(delivery ->
      assertThat(delivery.path("deliveryId").asText()).isEqualTo(deliveryId)
    );

    HttpResponse<String> resolved = post(
      "/api/v1/admin/accounts/" + accountId + "/mail-deliveries/" + deliveryId + "/reconciliation",
      adminToken,
      """
        {
          "decision":"CONFIRMED_SENT",
          "evidenceSource":"PROVIDER_SUPPORT",
          "evidenceReference":"provider ticket MAIL-1001",
          "reason":"provider support confirmed the SMTP transaction"
        }
        """
    );

    assertThat(resolved.statusCode()).as(resolved.body()).isEqualTo(200);
    assertThat(data(resolved).path("delivery").path("status").asText()).isEqualTo("SENT");
    assertThat(data(resolved).path("delivery").path("jobStatus").asText()).isEqualTo("COMPLETED");
    assertThat(data(resolved).path("successorDeliveryId").isNull()).isTrue();

    HttpResponse<String> repeated = post(
      "/api/v1/admin/accounts/" + accountId + "/mail-deliveries/" + deliveryId + "/reconciliation",
      adminToken,
      """
        {
          "decision":"CONFIRMED_SENT",
          "evidenceSource":"PROVIDER_SUPPORT",
          "evidenceReference":"provider ticket MAIL-1001",
          "reason":"duplicate operator submission"
        }
        """
    );
    assertThat(repeated.statusCode()).as(repeated.body()).isEqualTo(200);
    assertThat(data(repeated).path("replayed").asBoolean()).isTrue();
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AuditLog\" WHERE \"action\" = 'ACCOUNT_MAIL_DELIVERY_RECONCILED' " +
        "AND \"targetType\" = 'ACCOUNT' AND \"targetId\" = ?",
      Integer.class,
      accountId
    )).isEqualTo(1);
  }

  @Test
  void confirmedNotSentVerificationCreatesOneAuditedSuccessorWithoutActivatingTheAccount() throws Exception {
    String email = "support-reconcile-replace@example.com";
    HttpResponse<String> registration = post(
      "/api/v1/auth/register",
      null,
      "{\"email\":\"" + email + "\",\"password\":\"SupportReplace123456!\",\"nickname\":\"reconcile-replace\"}"
    );
    assertThat(registration.statusCode()).as(registration.body()).isEqualTo(200);
    String accountId = accountIdByEmail(email);
    String adminToken = login("admin@example.com", "Admin123456!");
    activateMailIndeterminate(adminToken, accountId);
    String deliveryId = data(get(
      "/api/v1/admin/accounts/" + accountId + "/verification-deliveries",
      adminToken
    )).get(0).path("deliveryId").asText();
    assertThat(mailJobRunner.runDelivery(deliveryId)).isTrue();

    HttpResponse<String> resolved = post(
      "/api/v1/admin/accounts/" + accountId + "/mail-deliveries/" + deliveryId + "/reconciliation",
      adminToken,
      """
        {
          "decision":"CONFIRMED_NOT_SENT",
          "evidenceSource":"PROVIDER_CONSOLE",
          "evidenceReference":"provider ticket MAIL-1002",
          "reason":"provider confirmed rejection before acceptance"
        }
        """
    );

    assertThat(resolved.statusCode()).as(resolved.body()).isEqualTo(200);
    String successorDeliveryId = data(resolved).path("successorDeliveryId").asText();
    assertThat(successorDeliveryId).isNotBlank().isNotEqualTo(deliveryId);
    assertThat(data(resolved).path("delivery").path("status").asText()).isEqualTo("SUPERSEDED");
    assertThat(data(resolved).path("delivery").path("jobStatus").asText()).isEqualTo("DEAD_LETTER");

    JsonNode deliveries = data(get(
      "/api/v1/admin/accounts/" + accountId + "/mail-deliveries",
      adminToken
    ));
    assertThat(deliveries).hasSize(2);
    assertThat(deliveries.get(0).path("deliveryId").asText()).isEqualTo(successorDeliveryId);
    assertThat(deliveries.get(0).path("purpose").asText()).isEqualTo("EMAIL_VERIFICATION");
    assertThat(deliveries.get(0).path("status").asText()).isEqualTo("PENDING");
    assertThat(deliveries.get(0).path("replacesDeliveryId").asText()).isEqualTo(deliveryId);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"status\"::text FROM \"User\" WHERE \"id\" = ?",
      String.class,
      accountId
    )).isEqualTo("PENDING_VERIFICATION");
  }

  @Test
  void confirmedNotSentPasswordResetInvalidatesTheOldWorkWithoutCreatingAReplacement() throws Exception {
    String email = "support-reconcile-reset@example.com";
    HttpResponse<String> registration = post(
      "/api/v1/auth/register",
      null,
      "{\"email\":\"" + email + "\",\"password\":\"SupportReset123456!\",\"nickname\":\"reconcile-reset\"}"
    );
    assertThat(registration.statusCode()).as(registration.body()).isEqualTo(200);
    String accountId = accountIdByEmail(email);
    String adminToken = login("admin@example.com", "Admin123456!");
    activateMailIndeterminate(adminToken, accountId);
    HttpResponse<String> requested = post(
      "/api/v1/auth/password-reset-requests",
      null,
      "{\"email\":\"" + email + "\"}"
    );
    assertThat(requested.statusCode()).as(requested.body()).isEqualTo(200);
    JsonNode before = data(get("/api/v1/admin/accounts/" + accountId + "/mail-deliveries", adminToken));
    String deliveryId = mailDeliveryByPurpose(before, "PASSWORD_RESET").path("deliveryId").asText();
    assertThat(mailJobRunner.runDelivery(deliveryId)).isTrue();

    HttpResponse<String> resolved = post(
      "/api/v1/admin/accounts/" + accountId + "/mail-deliveries/" + deliveryId + "/reconciliation",
      adminToken,
      """
        {
          "decision":"CONFIRMED_NOT_SENT",
          "evidenceSource":"MAIL_LOG",
          "evidenceReference":"provider ticket MAIL-1003",
          "reason":"provider confirmed rejection before acceptance"
        }
        """
    );

    assertThat(resolved.statusCode()).as(resolved.body()).isEqualTo(200);
    assertThat(data(resolved).path("successorDeliveryId").isNull()).isTrue();
    assertThat(data(resolved).path("delivery").path("status").asText()).isEqualTo("PERMANENT_FAILED");
    assertThat(data(resolved).path("delivery").path("jobStatus").asText()).isEqualTo("DEAD_LETTER");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AccountPasswordResetToken\" " +
        "WHERE \"userId\" = ? AND \"usedAt\" IS NULL AND \"invalidatedAt\" IS NULL",
      Integer.class,
      accountId
    )).isZero();
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AccountMailDelivery\" WHERE \"userId\" = ? AND \"kind\" = 'PASSWORD_RESET'",
      Integer.class,
      accountId
    )).isEqualTo(1);
  }

  @Test
  void reconciliationRequiresAccountSupportPermission() throws Exception {
    String email = "support-reconcile-denied@example.com";
    HttpResponse<String> registration = post(
      "/api/v1/auth/register",
      null,
      "{\"email\":\"" + email + "\",\"password\":\"SupportDenied123456!\",\"nickname\":\"reconcile-denied\"}"
    );
    assertThat(registration.statusCode()).as(registration.body()).isEqualTo(200);
    String accountId = accountIdByEmail(email);
    String adminToken = login("admin@example.com", "Admin123456!");
    activateMailIndeterminate(adminToken, accountId);
    String deliveryId = data(get(
      "/api/v1/admin/accounts/" + accountId + "/verification-deliveries",
      adminToken
    )).get(0).path("deliveryId").asText();
    assertThat(mailJobRunner.runDelivery(deliveryId)).isTrue();

    String playerToken = login("user@example.com", "User123456!");
    HttpResponse<String> denied = post(
      "/api/v1/admin/accounts/" + accountId + "/mail-deliveries/" + deliveryId + "/reconciliation",
      playerToken,
      """
        {
          "decision":"CONFIRMED_SENT",
          "evidenceSource":"OTHER",
          "evidenceReference":"no support evidence",
          "reason":"must not be authorized"
        }
        """
    );

    assertThat(denied.statusCode()).as(denied.body()).isEqualTo(403);
  }

  @Test
  void mailDeliveryReadAndReconciliationEnforceTheFullPermissionCombination() throws Exception {
    ReconciliationFixture fixture = indeterminateVerification(
      "support-permission-matrix@example.com",
      "SupportMatrix123456!",
      "permission-matrix"
    );
    String deliveriesPath = "/api/v1/admin/accounts/" + fixture.accountId() + "/mail-deliveries";
    String reconciliationPath = deliveriesPath + "/" + fixture.deliveryId() + "/reconciliation";
    String reconciliationBody = """
      {
        "decision":"CONFIRMED_SENT",
        "evidenceSource":"PROVIDER_SUPPORT",
        "evidenceReference":"provider ticket MAIL-1009",
        "reason":"the permission matrix must gate this decision"
      }
      """;

    String readOnly = operatorWithPermissions("matrix-read@example.com", "account.read");
    String supportOnly = operatorWithPermissions("matrix-support@example.com", "account.support.manage");
    String reconciliationOnly = operatorWithPermissions(
      "matrix-reconciliation@example.com",
      "account.mail.reconciliation.manage"
    );
    String readAndSupport = operatorWithPermissions(
      "matrix-read-support@example.com",
      "account.read",
      "account.support.manage"
    );
    String fullCombination = operatorWithPermissions(
      "matrix-full@example.com",
      "account.read",
      "account.support.manage",
      "account.mail.reconciliation.manage"
    );

    // Reading Mail Deliveries requires account.read AND account.support.manage.
    assertThat(get(deliveriesPath, readOnly).statusCode()).isEqualTo(403);
    assertThat(get(deliveriesPath, supportOnly).statusCode()).isEqualTo(403);
    assertThat(get(deliveriesPath, reconciliationOnly).statusCode()).isEqualTo(403);
    assertThat(get(deliveriesPath, readAndSupport).statusCode()).isEqualTo(200);

    // Reconciliation additionally requires account.mail.reconciliation.manage;
    // the reconciliation permission alone must not bypass the support pair.
    for (String deniedToken : List.of(readOnly, supportOnly, reconciliationOnly, readAndSupport)) {
      assertThat(post(reconciliationPath, deniedToken, reconciliationBody).statusCode()).isEqualTo(403);
    }
    assertDeliveryAndJobState(
      fixture.deliveryId(),
      "DELIVERY_INDETERMINATE",
      "RECONCILIATION_REQUIRED"
    );
    assertReconciliationArtifacts(fixture.accountId(), fixture.deliveryId(), 0);

    HttpResponse<String> resolved = post(reconciliationPath, fullCombination, reconciliationBody);
    assertThat(resolved.statusCode()).as(resolved.body()).isEqualTo(200);
    assertDeliveryAndJobState(fixture.deliveryId(), "SENT", "COMPLETED");
    assertReconciliationArtifacts(fixture.accountId(), fixture.deliveryId(), 1);
  }

  @Test
  void reconciliationRejectsExpiredStepUpWithoutChangingTheIndeterminateDelivery() throws Exception {
    ReconciliationFixture fixture = indeterminateVerification(
      "support-reconcile-step-up@example.com",
      "SupportStepUp123456!",
      "reconcile-step-up"
    );
    assertThat(jdbcTemplate.update(
      "UPDATE \"AuthSession\" SET \"stepUpAuthenticatedAt\" = CURRENT_TIMESTAMP - INTERVAL '11 minutes' " +
        "WHERE \"id\" = ? AND \"status\" = 'ACTIVE'",
      fixture.adminSessionId()
    )).isEqualTo(1);

    HttpResponse<String> rejected = post(
      "/api/v1/admin/accounts/" + fixture.accountId() + "/mail-deliveries/" +
        fixture.deliveryId() + "/reconciliation",
      fixture.adminToken(),
      """
        {
          "decision":"CONFIRMED_SENT",
          "evidenceSource":"PROVIDER_SUPPORT",
          "evidenceReference":"provider ticket MAIL-1004",
          "reason":"expired password step-up must block reconciliation"
        }
        """
    );

    assertThat(rejected.statusCode()).as(rejected.body()).isEqualTo(403);
    assertThat(JSON.readTree(rejected.body()).path("code").asText()).isEqualTo("STEP_UP_REQUIRED");
    assertDeliveryAndJobState(
      fixture.deliveryId(),
      "DELIVERY_INDETERMINATE",
      "RECONCILIATION_REQUIRED"
    );
    assertReconciliationArtifacts(fixture.accountId(), fixture.deliveryId(), 0);
  }

  @Test
  void reconciliationRejectsAConflictingDecisionWithoutDuplicatingEvidenceOrAudit() throws Exception {
    ReconciliationFixture fixture = indeterminateVerification(
      "support-reconcile-conflict@example.com",
      "SupportConflict123456!",
      "reconcile-conflict"
    );
    HttpResponse<String> confirmedSent = post(
      "/api/v1/admin/accounts/" + fixture.accountId() + "/mail-deliveries/" +
        fixture.deliveryId() + "/reconciliation",
      fixture.adminToken(),
      """
        {
          "decision":"CONFIRMED_SENT",
          "evidenceSource":"PROVIDER_SUPPORT",
          "evidenceReference":"provider ticket MAIL-1005",
          "reason":"provider support confirmed the SMTP transaction"
        }
        """
    );
    assertThat(confirmedSent.statusCode()).as(confirmedSent.body()).isEqualTo(200);

    HttpResponse<String> conflicting = post(
      "/api/v1/admin/accounts/" + fixture.accountId() + "/mail-deliveries/" +
        fixture.deliveryId() + "/reconciliation",
      fixture.adminToken(),
      """
        {
          "decision":"CONFIRMED_NOT_SENT",
          "evidenceSource":"PROVIDER_CONSOLE",
          "evidenceReference":"provider ticket MAIL-1006",
          "reason":"a later operator submitted the opposite decision"
        }
        """
    );

    assertThat(conflicting.statusCode()).as(conflicting.body()).isEqualTo(409);
    assertThat(JSON.readTree(conflicting.body()).path("code").asText()).isEqualTo("CONFLICT");
    assertDeliveryAndJobState(fixture.deliveryId(), "SENT", "COMPLETED");
    assertReconciliationArtifacts(fixture.accountId(), fixture.deliveryId(), 1);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"decision\" FROM \"AccountMailDeliveryReconciliation\" WHERE \"deliveryId\" = ?",
      String.class,
      fixture.deliveryId()
    )).isEqualTo("CONFIRMED_SENT");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"detailJson\"->>'decision' FROM \"AuditLog\" " +
        "WHERE \"action\" = 'ACCOUNT_MAIL_DELIVERY_RECONCILED' " +
        "AND \"detailJson\"->>'deliveryId' = ?",
      String.class,
      fixture.deliveryId()
    )).isEqualTo("CONFIRMED_SENT");
  }

  @Test
  void reconciliationDoesNotExposeADeliveryThroughAnotherAccountsPath() throws Exception {
    ReconciliationFixture fixture = indeterminateVerification(
      "support-reconcile-account-scope@example.com",
      "SupportAccountScope123456!",
      "reconcile-account-scope"
    );
    String otherAccountId = accountIdByEmail("tester@example.com");
    assertThat(otherAccountId).isNotEqualTo(fixture.accountId());

    HttpResponse<String> notFound = post(
      "/api/v1/admin/accounts/" + otherAccountId + "/mail-deliveries/" +
        fixture.deliveryId() + "/reconciliation",
      fixture.adminToken(),
      """
        {
          "decision":"CONFIRMED_SENT",
          "evidenceSource":"PROVIDER_SUPPORT",
          "evidenceReference":"provider ticket MAIL-1007",
          "reason":"the URL account must own the delivery"
        }
        """
    );

    assertThat(notFound.statusCode()).as(notFound.body()).isEqualTo(404);
    assertThat(JSON.readTree(notFound.body()).path("code").asText()).isEqualTo("NOT_FOUND");
    assertDeliveryAndJobState(
      fixture.deliveryId(),
      "DELIVERY_INDETERMINATE",
      "RECONCILIATION_REQUIRED"
    );
    assertReconciliationArtifacts(fixture.accountId(), fixture.deliveryId(), 0);
  }

  /**
   * Registers an operator Account, activates it, and grants exactly the given
   * permission codes through a dedicated non-system role, returning a token
   * whose recent-password step-up is fresh from the login.
   */
  private String operatorWithPermissions(String email, String... permissionCodes) throws Exception {
    String password = "OperatorMatrix123456!";
    HttpResponse<String> registration = post(
      "/api/v1/auth/register",
      null,
      "{\"email\":\"" + email + "\",\"password\":\"" + password + "\",\"nickname\":\"operator\"}"
    );
    assertThat(registration.statusCode()).as(registration.body()).isEqualTo(200);
    String operatorId = accountIdByEmail(email);
    jdbcTemplate.update("UPDATE \"User\" SET \"status\" = 'ACTIVE' WHERE \"id\" = ?", operatorId);

    String roleId = "role-matrix-" + UUID.randomUUID();
    // Keep the role code within the product's [A-Za-z][A-Za-z0-9_]* grammar.
    String roleCode = "ROLE_MATRIX_" + roleId.substring(roleId.length() - 12).replace("-", "").toUpperCase();
    jdbcTemplate.update(
      "INSERT INTO \"RoleDefinition\" (\"id\", \"code\", \"name\", \"isSystem\", \"updatedAt\") " +
        "VALUES (?, ?, 'Permission matrix role', false, CURRENT_TIMESTAMP)",
      roleId,
      roleCode
    );
    for (String permissionCode : permissionCodes) {
      assertThat(jdbcTemplate.update(
        "INSERT INTO \"RolePermission\" (\"id\", \"roleId\", \"permissionId\", \"createdAt\") " +
          "SELECT ?, ?, \"id\", CURRENT_TIMESTAMP FROM \"Permission\" WHERE \"code\" = ?",
        roleId + ":" + permissionCode,
        roleId,
        permissionCode
      )).as("permission %s exists", permissionCode).isEqualTo(1);
    }
    jdbcTemplate.update(
      "INSERT INTO \"UserRoleAssignment\" (\"id\", \"userId\", \"roleId\") VALUES (?, ?, ?)",
      "ura-" + roleId,
      operatorId,
      roleId
    );
    return login(email, password);
  }

  private ReconciliationFixture indeterminateVerification(
    String email,
    String password,
    String nickname
  ) throws Exception {
    HttpResponse<String> registration = post(
      "/api/v1/auth/register",
      null,
      "{\"email\":\"" + email + "\",\"password\":\"" + password + "\",\"nickname\":\"" + nickname + "\"}"
    );
    assertThat(registration.statusCode()).as(registration.body()).isEqualTo(200);
    String accountId = accountIdByEmail(email);

    HttpResponse<String> adminLogin = loginRaw("admin@example.com", "Admin123456!");
    assertThat(adminLogin.statusCode()).as(adminLogin.body()).isEqualTo(200);
    JsonNode authentication = data(adminLogin);
    String adminToken = authentication.path("accessToken").asText();
    String adminSessionId = authentication.at("/session/sessionId").asText();
    assertThat(adminToken).isNotBlank();
    assertThat(adminSessionId).isNotBlank();

    activateMailIndeterminate(adminToken, accountId);
    String deliveryId = data(get(
      "/api/v1/admin/accounts/" + accountId + "/verification-deliveries",
      adminToken
    )).get(0).path("deliveryId").asText();
    assertThat(deliveryId).isNotBlank();
    assertThat(mailJobRunner.runDelivery(deliveryId)).isTrue();
    assertDeliveryAndJobState(deliveryId, "DELIVERY_INDETERMINATE", "RECONCILIATION_REQUIRED");
    return new ReconciliationFixture(accountId, deliveryId, adminToken, adminSessionId);
  }

  private void assertDeliveryAndJobState(
    String deliveryId,
    String expectedDeliveryStatus,
    String expectedJobStatus
  ) {
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"status\" FROM \"AccountMailDelivery\" WHERE \"id\" = ?",
      String.class,
      deliveryId
    )).isEqualTo(expectedDeliveryStatus);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"status\" FROM \"AccountMailDeliveryJob\" WHERE \"deliveryId\" = ?",
      String.class,
      deliveryId
    )).isEqualTo(expectedJobStatus);
  }

  private String mailDeliveryAndJobState(String deliveryId) {
    return jdbcTemplate.queryForObject(
      """
        SELECT delivery."status" || ':' || job."status"
        FROM "AccountMailDelivery" delivery
        JOIN "AccountMailDeliveryJob" job ON job."deliveryId" = delivery."id"
        WHERE delivery."id" = ?
        """,
      String.class,
      deliveryId
    );
  }

  private int accountMailDeliveryCount(String accountId) {
    return jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AccountMailDelivery\" WHERE \"userId\" = ?",
      Integer.class,
      accountId
    );
  }

  private int accountMailJobCount(String accountId) {
    return jdbcTemplate.queryForObject(
      """
        SELECT COUNT(*)
        FROM "AccountMailDeliveryJob" job
        JOIN "AccountMailDelivery" delivery ON delivery."id" = job."deliveryId"
        WHERE delivery."userId" = ?
        """,
      Integer.class,
      accountId
    );
  }

  private int verificationTokenCount(String accountId) {
    return jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AccountVerificationToken\" WHERE \"userId\" = ?",
      Integer.class,
      accountId
    );
  }

  private boolean verificationTokenIsActive(String tokenId) {
    return jdbcTemplate.queryForObject(
      "SELECT \"usedAt\" IS NULL AND \"invalidatedAt\" IS NULL FROM \"AccountVerificationToken\" WHERE \"id\" = ?",
      Boolean.class,
      tokenId
    );
  }

  private void assertReconciliationArtifacts(String accountId, String deliveryId, int expectedCount) {
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AccountMailDeliveryReconciliation\" WHERE \"deliveryId\" = ?",
      Integer.class,
      deliveryId
    )).isEqualTo(expectedCount);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AuditLog\" " +
        "WHERE \"action\" = 'ACCOUNT_MAIL_DELIVERY_RECONCILED' " +
        "AND \"detailJson\"->>'deliveryId' = ?",
      Integer.class,
      deliveryId
    )).isEqualTo(expectedCount);
    if (expectedCount > 0) {
      assertThat(jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM \"AuditLog\" " +
          "WHERE \"action\" = 'ACCOUNT_MAIL_DELIVERY_RECONCILED' " +
          "AND \"targetType\" = 'ACCOUNT' AND \"targetId\" = ? " +
          "AND \"detailJson\"->>'deliveryId' = ?",
        Integer.class,
        accountId,
        deliveryId
      )).isEqualTo(expectedCount);
    }
  }

  private void activateMailIndeterminate(String adminToken, String accountId) throws Exception {
    HttpResponse<String> activation = post(
      "/api/v1/admin/test-console/scenarios/MAIL_INDETERMINATE",
      adminToken,
      "{\"scope\":\"account:" + accountId + "\",\"ttlSeconds\":60,\"parameters\":{}}"
    );
    assertThat(activation.statusCode()).as(activation.body()).isEqualTo(200);
  }

  private JsonNode mailDeliveryByPurpose(JsonNode deliveries, String purpose) {
    for (JsonNode delivery : deliveries) {
      if (purpose.equals(delivery.path("purpose").asText())) {
        return delivery;
      }
    }
    throw new AssertionError("No Mail Delivery found for purpose " + purpose + ": " + deliveries);
  }

  private String accountIdByEmail(String email) {
    return jdbcTemplate.queryForObject("SELECT \"id\" FROM \"User\" WHERE \"email\" = ?", String.class, email);
  }

  private String login(String email, String password) throws Exception {
    HttpResponse<String> response = loginRaw(email, password);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return data(response).path("accessToken").asText();
  }

  private HttpResponse<String> loginRaw(String email, String password) throws Exception {
    return post("/api/v1/auth/login", null, "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
  }

  private JsonNode data(HttpResponse<String> response) throws Exception {
    return JSON.readTree(response.body()).path("data");
  }

  private HttpResponse<String> get(String path, String token) throws Exception {
    HttpRequest.Builder request = HttpRequest.newBuilder(uri(path));
    if (token != null) request.header("Authorization", "Bearer " + token);
    return client().send(request.GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
  }

  private HttpResponse<String> post(String path, String token, String body) throws Exception {
    HttpRequest.Builder request = HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json");
    if (token != null) request.header("Authorization", "Bearer " + token);
    return client().send(
      request.POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build(),
      HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
    );
  }

  private HttpClient client() {
    return HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
  }

  private URI uri(String path) {
    return URI.create("http://127.0.0.1:" + port + path);
  }

  private record ReconciliationFixture(
    String accountId,
    String deliveryId,
    String adminToken,
    String adminSessionId
  ) {}
}

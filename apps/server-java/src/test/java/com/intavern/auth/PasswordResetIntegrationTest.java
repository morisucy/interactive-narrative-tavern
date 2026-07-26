package com.intavern.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.security.PasswordHasher;
import com.intavern.security.TokenService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(
  webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
  properties = "intavern.mail-job.runner.max-attempts=1"
)
class PasswordResetIntegrationTest {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

  @LocalServerPort
  private int port;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @SpyBean
  private PasswordHasher passwordHasher;

  @Autowired
  private TokenService tokenService;

  @Autowired
  private AccountMailDeliveryStatusService deliveryStatusService;

  @Autowired
  private AccountMailDeliveryJobRunner mailJobRunner;

  @MockBean
  private AccountMailDelivery mailDelivery;

  private final BlockingQueue<AccountMailDeliveryCommand> deliveries = new LinkedBlockingQueue<>();

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @BeforeEach
  void captureDeliveries() {
    deliveries.clear();
    reset(mailDelivery);
    doAnswer(invocation -> {
      deliveries.add(invocation.getArgument(0));
      return null;
    }).when(mailDelivery).deliver(any());
  }

  @Test
  void resetIsEnumerationSafeAndAtomicallyReplacesPasswordAndRevokesSessions() throws Exception {
    String email = uniqueEmail("complete");
    String accountId = insertAccount(email, "OldPassword123!");
    HttpResponse<String> firstLogin = login(email, "OldPassword123!");
    HttpResponse<String> secondLogin = login(email, "OldPassword123!");
    String accessToken = OBJECT_MAPPER.readTree(firstLogin.body()).at("/data/accessToken").asText();
    String refreshCookie = cookie(firstLogin);

    HttpResponse<String> known = requestReset(email);
    HttpResponse<String> unknown = requestReset(uniqueEmail("missing"));
    assertThat(known.statusCode()).isEqualTo(200);
    assertThat(unknown.statusCode()).isEqualTo(200);
    assertThat(OBJECT_MAPPER.readTree(known.body()).path("data"))
      .isEqualTo(OBJECT_MAPPER.readTree(unknown.body()).path("data"));

    AccountMailDeliveryCommand command = runSuccessfulPasswordResetDelivery(accountId);
    assertThat(command.accountId()).isEqualTo(accountId);
    assertThat(command.purpose()).isEqualTo(MailDeliveryPurpose.PASSWORD_RESET);
    assertThat(command.recipient()).isEqualTo(email);
    String rawToken = command.rawToken();
    Map<String, Object> storedToken = jdbcTemplate.queryForMap("""
      SELECT "tokenHash", "usedAt", "invalidatedAt"
      FROM "AccountPasswordResetToken"
      WHERE "userId" = ?
      """, accountId);
    assertThat(storedToken.get("tokenHash")).isEqualTo(tokenService.sha256Hex(rawToken));
    assertThat(storedToken.values()).doesNotContain(rawToken);

    jdbcTemplate.update("UPDATE \"User\" SET \"status\" = 'DISABLED' WHERE \"id\" = ?", accountId);
    HttpResponse<String> confirmed = confirmReset(rawToken, "NewPassword123!");
    assertThat(confirmed.statusCode()).isEqualTo(200);
    assertThat(confirmed.headers().firstValue("set-cookie").orElseThrow()).contains("Max-Age=0");

    String storedPassword = jdbcTemplate.queryForObject(
      "SELECT \"passwordHash\" FROM \"User\" WHERE \"id\" = ?", String.class, accountId
    );
    assertThat(passwordHasher.matches("NewPassword123!", storedPassword)).isTrue();
    assertThat(passwordHasher.matches("OldPassword123!", storedPassword)).isFalse();
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"status\"::text FROM \"User\" WHERE \"id\" = ?", String.class, accountId
    )).isEqualTo("DISABLED");
    assertThat(jdbcTemplate.queryForObject("""
      SELECT COUNT(*) FROM "AuthSession" WHERE "userId" = ? AND "status" = 'ACTIVE'
      """, Integer.class, accountId)).isZero();
    assertThat(jdbcTemplate.queryForObject("""
      SELECT COUNT(*) FROM "AuthSession" WHERE "userId" = ? AND "status" = 'REVOKED'
      """, Integer.class, accountId)).isEqualTo(2);
    assertThat(authorizedMe(accessToken).statusCode()).isEqualTo(401);
    assertThat(refresh(refreshCookie).statusCode()).isEqualTo(401);

    HttpResponse<String> reused = confirmReset(rawToken, "AnotherPassword123!");
    assertThat(reused.statusCode()).isEqualTo(400);
    assertThat(OBJECT_MAPPER.readTree(reused.body()).path("code").asText())
      .isEqualTo("PASSWORD_RESET_TOKEN_INVALID");
    String auditJson = jdbcTemplate.queryForObject("""
      SELECT "detailJson"::text FROM "AuditLog"
      WHERE "targetId" = ? AND "action" = 'ACCOUNT_PASSWORD_RESET_COMPLETED'
      """, String.class, accountId);
    assertThat(auditJson)
      .doesNotContain(rawToken)
      .doesNotContain("OldPassword123!")
      .doesNotContain("NewPassword123!")
      .doesNotContain(storedPassword);
  }

  @Test
  void oneResetTokenCanOnlyBeConfirmedOnceConcurrently() throws Exception {
    String email = uniqueEmail("concurrent");
    String accountId = insertAccount(email, "OldPassword123!");
    requestReset(email);
    String rawToken = runSuccessfulPasswordResetDelivery(accountId).rawToken();
    CountDownLatch start = new CountDownLatch(1);

    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      Future<Integer> first = executor.submit(() -> confirmAfter(start, rawToken, "FirstPassword123!"));
      Future<Integer> second = executor.submit(() -> confirmAfter(start, rawToken, "SecondPassword123!"));
      start.countDown();

      assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(200, 400);
    }
  }

  @Test
  void resetWaitsForAnOldPasswordLoginAndRevokesTheSessionItCreates() throws Exception {
    String email = uniqueEmail("login-race");
    String accountId = insertAccount(email, "OldPassword123!");
    requestReset(email);
    String rawToken = runSuccessfulPasswordResetDelivery(accountId).rawToken();
    CountDownLatch loginHoldingAccountLock = new CountDownLatch(1);
    CountDownLatch releaseLogin = new CountDownLatch(1);
    doAnswer(invocation -> {
      if ("OldPassword123!".equals(invocation.getArgument(0))) {
        loginHoldingAccountLock.countDown();
        releaseLogin.await();
      }
      return invocation.callRealMethod();
    }).when(passwordHasher).matches(anyString(), anyString());

    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      Future<HttpResponse<String>> login = executor.submit(() -> login(email, "OldPassword123!"));
      await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
        assertThat(loginHoldingAccountLock.getCount()).isZero()
      );
      Future<HttpResponse<String>> reset = executor.submit(() -> confirmReset(rawToken, "NewPassword123!"));
      await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
        assertThat(jdbcTemplate.queryForObject("""
          SELECT COUNT(*)
          FROM pg_stat_activity
          WHERE datname = current_database() AND wait_event_type = 'Lock'
          """, Integer.class)).isPositive()
      );
      releaseLogin.countDown();

      HttpResponse<String> loginResponse = login.get();
      assertThat(loginResponse.statusCode()).isEqualTo(200);
      assertThat(reset.get().statusCode()).isEqualTo(200);
      String accessToken = OBJECT_MAPPER.readTree(loginResponse.body()).at("/data/accessToken").asText();
      assertThat(authorizedMe(accessToken).statusCode()).isEqualTo(401);
      assertThat(jdbcTemplate.queryForObject("""
        SELECT COUNT(*) FROM "AuthSession" WHERE "userId" = ? AND "status" = 'ACTIVE'
        """, Integer.class, accountId)).isZero();
      assertThat(jdbcTemplate.queryForObject("""
        SELECT COUNT(*) FROM "AuthSession" WHERE "userId" = ? AND "status" = 'REVOKED'
        """, Integer.class, accountId)).isEqualTo(1);
    } finally {
      releaseLogin.countDown();
    }
  }

  @ParameterizedTest
  @EnumSource(MailDeliveryFailureClass.class)
  void classifiedProviderFailurePersistsItsStableTerminalDecision(
    MailDeliveryFailureClass failureClass
  ) throws Exception {
    String email = uniqueEmail("delivery-" + failureClass.name().toLowerCase());
    String accountId = insertAccount(email, "OldPassword123!");
    reset(mailDelivery);
    String errorCode = "TEST_MAIL_" + failureClass.name();
    doThrow(new MailDeliveryFailure(failureClass, errorCode)).when(mailDelivery).deliver(any());
    String expectedStatus = switch (failureClass) {
      case TRANSIENT -> "RETRYABLE_FAILED";
      case PERMANENT -> "PERMANENT_FAILED";
      case INDETERMINATE -> "DELIVERY_INDETERMINATE";
    };
    String expectedJobStatus = switch (failureClass) {
      case TRANSIENT, PERMANENT -> "DEAD_LETTER";
      case INDETERMINATE -> "RECONCILIATION_REQUIRED";
    };
    String expectedTerminalReason = failureClass == MailDeliveryFailureClass.TRANSIENT
      ? "MAIL_RETRY_EXHAUSTED"
      : errorCode;

    HttpResponse<String> response = requestReset(email);
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(OBJECT_MAPPER.readTree(response.body()).at("/data/accepted").asBoolean()).isTrue();
    String deliveryId = runPasswordResetDelivery(accountId);
    assertThat(jdbcTemplate.queryForMap("""
      SELECT "status", "failureClass", "attemptCount", "lastErrorCode", "terminalReasonCode"
      FROM "AccountMailDelivery"
      WHERE "id" = ?
      """, deliveryId))
      .containsEntry("status", expectedStatus)
      .containsEntry("failureClass", failureClass.name())
      .containsEntry("attemptCount", 1)
      .containsEntry("lastErrorCode", errorCode)
      .containsEntry("terminalReasonCode", expectedTerminalReason);
    assertThat(jdbcTemplate.queryForMap("""
      SELECT "status", "lastFailureClass", "lastErrorCode"
      FROM "AccountMailDeliveryJob"
      WHERE "deliveryId" = ?
      """, deliveryId))
      .containsEntry("status", expectedJobStatus)
      .containsEntry("lastFailureClass", failureClass.name())
      .containsEntry("lastErrorCode", errorCode);
  }

  @Test
  void unclassifiedProviderFailureIsPersistedAsDeliveryIndeterminate() throws Exception {
    String email = uniqueEmail("delivery-unclassified");
    String accountId = insertAccount(email, "OldPassword123!");
    reset(mailDelivery);
    doThrow(new IllegalStateException("provider unavailable")).when(mailDelivery).deliver(any());

    HttpResponse<String> response = requestReset(email);

    assertThat(response.statusCode()).isEqualTo(200);
    String deliveryId = runPasswordResetDelivery(accountId);
    assertThat(jdbcTemplate.queryForMap("""
      SELECT "status", "failureClass", "attemptCount", "lastErrorCode", "terminalReasonCode"
      FROM "AccountMailDelivery"
      WHERE "id" = ?
      """, deliveryId))
      .containsEntry("status", "DELIVERY_INDETERMINATE")
      .containsEntry("failureClass", "INDETERMINATE")
      .containsEntry("attemptCount", 1)
      .containsEntry("lastErrorCode", "MAIL_DELIVERY_UNCLASSIFIED")
      .containsEntry("terminalReasonCode", "MAIL_DELIVERY_UNCLASSIFIED");
    assertThat(jdbcTemplate.queryForMap("""
      SELECT "status", "lastFailureClass", "lastErrorCode"
      FROM "AccountMailDeliveryJob"
      WHERE "deliveryId" = ?
      """, deliveryId))
      .containsEntry("status", "RECONCILIATION_REQUIRED")
      .containsEntry("lastFailureClass", "INDETERMINATE")
      .containsEntry("lastErrorCode", "MAIL_DELIVERY_UNCLASSIFIED");
  }

  @Test
  void terminalDeliveryReplayIsIdempotentAndTokenCleanupRetainsTheDeliveryFact() throws Exception {
    String email = uniqueEmail("delivery-retention");
    String accountId = insertAccount(email, "OldPassword123!");
    requestReset(email);
    AccountMailDeliveryCommand command = runSuccessfulPasswordResetDelivery(accountId);

    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"status\" FROM \"AccountMailDelivery\" WHERE \"id\" = ?",
      String.class,
      command.deliveryId()
    )).isEqualTo("SENT");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"status\" FROM \"AccountMailDeliveryJob\" WHERE \"deliveryId\" = ?",
      String.class,
      command.deliveryId()
    )).isEqualTo("COMPLETED");
    deliveryStatusService.markSent(command.deliveryId(), Instant.now());
    assertThatThrownBy(() -> deliveryStatusService.markFailure(
      command.deliveryId(),
      MailDeliveryFailureClass.TRANSIENT,
      "DELIVERY_UNAVAILABLE",
      Instant.now()
    )).isInstanceOf(IllegalStateException.class);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"attemptCount\" FROM \"AccountMailDelivery\" WHERE \"id\" = ?",
      Integer.class,
      command.deliveryId()
    )).isEqualTo(1);

    String tokenId = jdbcTemplate.queryForObject(
      "SELECT \"passwordResetTokenId\" FROM \"AccountMailDelivery\" WHERE \"id\" = ?",
      String.class,
      command.deliveryId()
    );
    jdbcTemplate.update("DELETE FROM \"AccountPasswordResetToken\" WHERE \"id\" = ?", tokenId);
    assertThat(jdbcTemplate.queryForMap("""
      SELECT "status", "passwordResetTokenId", "tokenReferenceId", "userId"
      FROM "AccountMailDelivery"
      WHERE "id" = ?
      """, command.deliveryId()))
      .containsEntry("status", "SENT")
      .containsEntry("passwordResetTokenId", null)
      .containsEntry("tokenReferenceId", tokenId)
      .containsEntry("userId", accountId);
  }

  private String insertAccount(String email, String password) {
    String accountId = UUID.randomUUID().toString();
    jdbcTemplate.update("""
      INSERT INTO "User" (
        "id", "email", "nickname", "passwordHash", "role", "status", "registerSource",
        "emailVerifiedAt", "createdAt", "updatedAt"
      ) VALUES (?, ?, ?, ?, 'USER', 'ACTIVE', 'LOCAL', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
      """, accountId, email, email.substring(0, email.indexOf('@')), passwordHasher.hash(password));
    return accountId;
  }

  private AccountMailDeliveryCommand runSuccessfulPasswordResetDelivery(String accountId) {
    String deliveryId = runPasswordResetDelivery(accountId);
    assertThat(deliveries).hasSize(1);
    AccountMailDeliveryCommand command = deliveries.remove();
    assertThat(command.deliveryId()).isEqualTo(deliveryId);
    return command;
  }

  private String runPasswordResetDelivery(String accountId) {
    List<String> deliveryIds = jdbcTemplate.queryForList("""
      SELECT "id"
      FROM "AccountMailDelivery"
      WHERE "userId" = ? AND "kind" = 'PASSWORD_RESET'
      """, String.class, accountId);
    assertThat(deliveryIds).singleElement();
    String deliveryId = deliveryIds.getFirst();
    assertThat(mailJobRunner.runDelivery(deliveryId)).isTrue();
    return deliveryId;
  }

  private HttpResponse<String> requestReset(String email) throws Exception {
    return jsonPost("/api/v1/auth/password-reset-requests", "{\"email\":\"" + email + "\"}");
  }

  private HttpResponse<String> confirmReset(String token, String newPassword) throws Exception {
    return jsonPost(
      "/api/v1/auth/password-reset-confirmations",
      "{\"token\":\"" + token + "\",\"newPassword\":\"" + newPassword + "\"}"
    );
  }

  private HttpResponse<String> login(String email, String password) throws Exception {
    return jsonPost(
      "/api/v1/auth/login",
      "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"
    );
  }

  private HttpResponse<String> authorizedMe(String accessToken) throws Exception {
    return send(HttpRequest.newBuilder(uri("/api/v1/auth/me"))
      .header("Authorization", "Bearer " + accessToken)
      .GET()
      .build());
  }

  private HttpResponse<String> refresh(String refreshCookie) throws Exception {
    return send(HttpRequest.newBuilder(uri("/api/v1/auth/refresh"))
      .header("Cookie", refreshCookie)
      .header("Origin", "http://localhost:5173")
      .POST(HttpRequest.BodyPublishers.noBody())
      .build());
  }

  private HttpResponse<String> jsonPost(String path, String body) throws Exception {
    return send(HttpRequest.newBuilder(uri(path))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
      .build());
  }

  private HttpResponse<String> send(HttpRequest request) throws Exception {
    return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
  }

  private URI uri(String path) {
    return URI.create("http://127.0.0.1:" + port + path);
  }

  private String cookie(HttpResponse<String> response) {
    String setCookie = response.headers().firstValue("set-cookie").orElseThrow();
    return setCookie.substring(0, setCookie.indexOf(';'));
  }

  private int confirmAfter(CountDownLatch start, String token, String newPassword) throws Exception {
    start.await();
    return confirmReset(token, newPassword).statusCode();
  }

  private String uniqueEmail(String prefix) {
    return prefix + "-" + UUID.randomUUID() + "@example.com";
  }
}

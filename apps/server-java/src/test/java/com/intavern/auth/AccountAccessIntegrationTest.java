package com.intavern.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import cn.dev33.satoken.stp.StpUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AccountAccessIntegrationTest {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

  @LocalServerPort
  private int port;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @Autowired
  private AccountMailDeliveryJobRunner mailJobRunner;

  @MockBean
  private AccountMailDelivery verificationDelivery;

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("intavern.fixtures.enabled", () -> "true");
    registry.add("intavern.test-console.enabled", () -> "true");
  }

  @Test
  void legacyAccountRoleCannotGrantAdministrativeAccess() throws Exception {
    jdbcTemplate.update("DELETE FROM \"UserRoleAssignment\" WHERE \"userId\" = ?", "user-normal");
    jdbcTemplate.update("UPDATE \"User\" SET \"role\" = 'ADMIN' WHERE \"id\" = ?", "user-normal");

    HttpResponse<String> login = send(HttpRequest.newBuilder(uri("/api/v1/auth/login"))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(
        "{\"email\":\"user@example.com\",\"password\":\"User123456!\"}",
        StandardCharsets.UTF_8
      ))
      .build());
    assertThat(login.statusCode()).isEqualTo(200);
    JsonNode loginBody = OBJECT_MAPPER.readTree(login.body());
    assertThat(loginBody.at("/data/capabilities/roles").isEmpty()).isTrue();
    String accessToken = loginBody.at("/data/accessToken").asText();

    HttpResponse<String> accounts = send(HttpRequest.newBuilder(uri("/api/v1/admin/accounts"))
      .header("Authorization", "Bearer " + accessToken)
      .GET()
      .build());

    assertThat(accounts.statusCode()).isEqualTo(403);
    JsonNode error = OBJECT_MAPPER.readTree(accounts.body());
    assertThat(error.at("/code").asText()).isEqualTo("FORBIDDEN");
    assertThat(error.at("/traceId").asText()).isNotBlank();
  }

  @Test
  void invalidBearerTokenUsesTheStableUnauthorizedEnvelope() throws Exception {
    HttpResponse<String> response = authorizedGet("/api/v1/admin/accounts", "invalid-access-token");

    assertThat(response.statusCode()).isEqualTo(401);
    JsonNode error = OBJECT_MAPPER.readTree(response.body());
    assertThat(error.at("/code").asText()).isEqualTo("UNAUTHORIZED");
    assertThat(error.at("/traceId").asText()).isNotBlank();
  }

  @Test
  void saTokenInvalidationEndsAccessEvenWhileTheDurableSessionExists() throws Exception {
    String accessToken = login("tester@example.com", "Tester123456!");

    StpUtil.logoutByTokenValue(accessToken);

    HttpResponse<String> response = authorizedGet("/api/v1/auth/me", accessToken);
    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(OBJECT_MAPPER.readTree(response.body()).at("/code").asText()).isEqualTo("UNAUTHORIZED");
  }

  @Test
  void registrationCreatesPendingAccountWithoutRolesOrQuota() throws Exception {
    HttpResponse<String> registration = send(HttpRequest.newBuilder(uri("/api/v1/auth/register"))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(
        "{\"email\":\"pending@example.com\",\"password\":\"Pending123456!\",\"nickname\":\"pending\"}",
        StandardCharsets.UTF_8
      ))
      .build());

    assertThat(registration.statusCode()).isEqualTo(200);
    JsonNode registrationBody = OBJECT_MAPPER.readTree(registration.body());
    assertThat(registrationBody.at("/data/account").isNull()).isTrue();
    assertThat(registrationBody.at("/data/verificationRequired").asBoolean()).isTrue();
    assertThat(registrationBody.at("/data/authentication").isNull()).isTrue();

    HttpResponse<String> login = send(HttpRequest.newBuilder(uri("/api/v1/auth/login"))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(
        "{\"email\":\"pending@example.com\",\"password\":\"Pending123456!\"}",
        StandardCharsets.UTF_8
      ))
      .build());
    assertThat(login.statusCode()).isEqualTo(200);
    JsonNode loginBody = OBJECT_MAPPER.readTree(login.body());
    assertThat(loginBody.at("/data/account/status").asText()).isEqualTo("PENDING_VERIFICATION");
    assertThat(loginBody.at("/data/capabilities/roles").isEmpty()).isTrue();
    assertThat(loginBody.at("/data/capabilities/currentQuota").isNull()).isTrue();
    String pendingAccessToken = loginBody.at("/data/accessToken").asText();
    assertThat(authorizedGet("/api/v1/auth/me", pendingAccessToken).statusCode()).isEqualTo(200);
    assertThat(authorizedGet("/api/v1/admin/accounts", pendingAccessToken).statusCode()).isEqualTo(403);
  }

  @Test
  void registrationDoesNotRevealWhetherAnEmailAlreadyExists() throws Exception {
    String email = "enumeration-resistant@example.com";
    HttpResponse<String> created = register(email, "Enumeration123456!", "enumeration");
    HttpResponse<String> duplicate = register(email, "Different123456!", "different-name");

    assertThat(created.statusCode()).isEqualTo(200);
    assertThat(duplicate.statusCode()).isEqualTo(200);
    assertThat(OBJECT_MAPPER.readTree(duplicate.body()).at("/data"))
      .isEqualTo(OBJECT_MAPPER.readTree(created.body()).at("/data"));
  }

  @Test
  void pendingAccountCanResendItsOwnVerificationWithinAuthenticatedBoundaries() throws Exception {
    assertThat(authorizedPost("/api/v1/auth/email-verification-resends", "invalid-access-token").statusCode())
      .isEqualTo(401);

    String email = "owner-resend@example.com";
    assertThat(register(email, "OwnerResend123456!", "owner-resend").statusCode()).isEqualTo(200);
    jdbcTemplate.update("""
      UPDATE "AccountMailDelivery"
      SET "createdAt" = "createdAt" - INTERVAL '2 minutes',
          "updatedAt" = "updatedAt" - INTERVAL '2 minutes'
      WHERE "userId" = (SELECT "id" FROM "User" WHERE "email" = ?)
        AND "kind" = 'EMAIL_VERIFICATION'
      """, email);

    String pendingToken = login(email, "OwnerResend123456!");
    HttpResponse<String> resent = authorizedPost("/api/v1/auth/email-verification-resends", pendingToken);

    assertThat(resent.statusCode()).as(resent.body()).isEqualTo(200);
    assertThat(OBJECT_MAPPER.readTree(resent.body()).at("/data/accepted").asBoolean()).isTrue();
    assertThat(jdbcTemplate.queryForObject("""
      SELECT COUNT(*) FROM "AccountMailDelivery"
      WHERE "userId" = (SELECT "id" FROM "User" WHERE "email" = ?)
        AND "kind" = 'EMAIL_VERIFICATION'
      """, Integer.class, email)).isEqualTo(2);
    assertThat(jdbcTemplate.queryForObject("""
      SELECT COUNT(*) FROM "AccountVerificationToken"
      WHERE "userId" = (SELECT "id" FROM "User" WHERE "email" = ?)
        AND "usedAt" IS NULL AND "invalidatedAt" IS NULL
      """, Integer.class, email)).isEqualTo(1);
    assertThat(jdbcTemplate.queryForObject("""
      SELECT COUNT(*) FROM "AuditLog"
      WHERE "operatorUserId" = (SELECT "id" FROM "User" WHERE "email" = ?)
        AND "targetId" = "operatorUserId"
        AND "action" = 'ACCOUNT_VERIFICATION_DELIVERY_RESENT_BY_OWNER'
      """, Integer.class, email)).isEqualTo(1);

    HttpResponse<String> cooldown = authorizedPost("/api/v1/auth/email-verification-resends", pendingToken);
    assertThat(cooldown.statusCode()).isEqualTo(429);
    assertThat(OBJECT_MAPPER.readTree(cooldown.body()).at("/code").asText()).isEqualTo("RATE_LIMITED");

    String activeToken = login("user@example.com", "User123456!");
    HttpResponse<String> activeAccount = authorizedPost(
      "/api/v1/auth/email-verification-resends", activeToken
    );
    assertThat(activeAccount.statusCode()).isEqualTo(409);
    assertThat(OBJECT_MAPPER.readTree(activeAccount.body()).at("/code").asText()).isEqualTo("CONFLICT");
  }

  @Test
  void registrationIsRateLimitedWithAStableErrorEnvelope() throws Exception {
    String email = "rate-limited@example.com";
    for (int attempt = 1; attempt <= 5; attempt++) {
      assertThat(register(email, "RateLimited123456!", "rate-limited").statusCode()).isEqualTo(200);
    }

    HttpResponse<String> rejected = register(email, "RateLimited123456!", "rate-limited");
    assertThat(rejected.statusCode()).isEqualTo(429);
    JsonNode error = OBJECT_MAPPER.readTree(rejected.body());
    assertThat(error.at("/code").asText()).isEqualTo("RATE_LIMITED");
    assertThat(error.at("/traceId").asText()).isNotBlank();
  }

  @Test
  void pendingAccountCannotUsePermissionsFromAnAssignedRole() throws Exception {
    String email = "pending-admin@example.com";
    register(email, "PendingAdmin123456!", "pending-admin");
    String accountId = jdbcTemplate.queryForObject(
      "SELECT \"id\" FROM \"User\" WHERE \"email\" = ?",
      String.class,
      email
    );
    jdbcTemplate.update("""
      INSERT INTO "UserRoleAssignment" ("id", "userId", "roleId", "assignmentSource", "assignedAt")
      VALUES (?, ?, 'role-admin', 'ADMIN', CURRENT_TIMESTAMP)
      """, accountId + "-role-admin", accountId);

    String accessToken = login(email, "PendingAdmin123456!");

    assertThat(authorizedGet("/api/v1/admin/accounts", accessToken).statusCode()).isEqualTo(403);
  }

  @Test
  void emailVerificationActivatesAccountExactlyOnce() throws Exception {
    publishFreeQuotaRevision();
    String email = "verified@example.com";
    send(HttpRequest.newBuilder(uri("/api/v1/auth/register"))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(
        "{\"email\":\"" + email + "\",\"password\":\"Verified123456!\",\"nickname\":\"verified\"}",
        StandardCharsets.UTF_8
      ))
      .build());

    ArgumentCaptor<AccountMailDeliveryCommand> commandCaptor =
      ArgumentCaptor.forClass(AccountMailDeliveryCommand.class);
    String deliveryId = deliveryId(email, MailDeliveryPurpose.EMAIL_VERIFICATION);
    assertThat(mailJobRunner.runDelivery(deliveryId)).isTrue();
    verify(verificationDelivery).deliver(commandCaptor.capture());
    AccountMailDeliveryCommand command = commandCaptor.getValue();
    assertThat(command.accountId()).isEqualTo(jdbcTemplate.queryForObject(
      "SELECT \"id\" FROM \"User\" WHERE \"email\" = ?", String.class, email
    ));
    assertThat(command.purpose()).isEqualTo(MailDeliveryPurpose.EMAIL_VERIFICATION);
    assertThat(command.recipient()).isEqualTo(email);
    String verificationToken = command.rawToken();
    assertThat(jdbcTemplate.queryForMap("""
      SELECT "status", "attemptCount", "lastErrorCode"
      FROM "AccountMailDelivery"
      WHERE "id" = ?
      """, deliveryId))
      .containsEntry("status", "SENT")
      .containsEntry("attemptCount", 1)
      .containsEntry("lastErrorCode", null);

    HttpResponse<String> verified = send(HttpRequest.newBuilder(uri("/api/v1/auth/verify-email"))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(
        "{\"token\":\"" + verificationToken + "\"}",
        StandardCharsets.UTF_8
      ))
      .build());
    assertThat(verified.statusCode()).isEqualTo(200);
    JsonNode verifiedBody = OBJECT_MAPPER.readTree(verified.body());
    assertThat(verifiedBody.at("/data/account/status").asText()).isEqualTo("ACTIVE");
    assertThat(verifiedBody.at("/data/capabilities/roles/0").asText()).isEqualTo("USER");
    assertThat(verifiedBody.at("/data/capabilities/currentQuota/planCode").asText()).isEqualTo("FREE");

    HttpResponse<String> reused = send(HttpRequest.newBuilder(uri("/api/v1/auth/verify-email"))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(
        "{\"token\":\"" + verificationToken + "\"}",
        StandardCharsets.UTF_8
      ))
      .build());
    assertThat(reused.statusCode()).isEqualTo(400);
    assertThat(OBJECT_MAPPER.readTree(reused.body()).at("/code").asText())
      .isEqualTo("VERIFICATION_TOKEN_INVALID");
  }

  @Test
  void mailOutageLeavesThePendingAccountAndSchedulesRetryableWork() throws Exception {
    String email = "mail-outage@example.com";
    doThrow(new MailDeliveryFailure(
      MailDeliveryFailureClass.TRANSIENT,
      "SMTP_TRANSIENT_FAILURE"
    ))
      .when(verificationDelivery).deliver(org.mockito.ArgumentMatchers.argThat(command ->
        command.purpose() == MailDeliveryPurpose.EMAIL_VERIFICATION && email.equals(command.recipient())
      ));

    HttpResponse<String> registration = register(email, "MailOutage123456!", "mail-outage");

    assertThat(registration.statusCode()).as(registration.body()).isEqualTo(200);
    assertThat(OBJECT_MAPPER.readTree(registration.body()).at("/data/verificationRequired").asBoolean()).isTrue();
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"status\"::text FROM \"User\" WHERE \"email\" = ?", String.class, email
    )).isEqualTo("PENDING_VERIFICATION");
    String deliveryId = deliveryId(email, MailDeliveryPurpose.EMAIL_VERIFICATION);
    assertThat(mailJobRunner.runDelivery(deliveryId)).isTrue();
    assertThat(jdbcTemplate.queryForMap("""
      SELECT "status", "failureClass", "attemptCount", "lastErrorCode"
      FROM "AccountMailDelivery"
      WHERE "id" = ?
      """, deliveryId))
      .containsEntry("status", "PENDING")
      .containsEntry("failureClass", null)
      .containsEntry("attemptCount", 1)
      .containsEntry("lastErrorCode", null);
    assertThat(jdbcTemplate.queryForMap("""
      SELECT "status", "lastFailureClass", "lastErrorCode"
      FROM "AccountMailDeliveryJob"
      WHERE "deliveryId" = ?
      """, deliveryId))
      .containsEntry("status", "READY")
      .containsEntry("lastFailureClass", "TRANSIENT")
      .containsEntry("lastErrorCode", "SMTP_TRANSIENT_FAILURE");
  }

  @Test
  void roleAssignmentsUnionPermissionsAndRevocationTakesEffect() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    String testerToken = login("tester@example.com", "Tester123456!");

    HttpResponse<String> beforeAssignment = authorizedGet("/api/v1/admin/accounts", testerToken);
    assertThat(beforeAssignment.statusCode()).isEqualTo(403);

    HttpResponse<String> assigned = send(HttpRequest.newBuilder(
        uri("/api/v1/admin/accounts/user-tester/roles/ADMIN"))
      .header("Authorization", "Bearer " + adminToken)
      .header("Content-Type", "application/json")
      .PUT(HttpRequest.BodyPublishers.ofString("{\"reason\":\"grant support access\"}"))
      .build());
    assertThat(assigned.statusCode()).isEqualTo(200);
    assertThat(OBJECT_MAPPER.readTree(assigned.body()).at("/data/roles").toString())
      .isEqualTo("[\"ADMIN\",\"TESTER\"]");
    assertThat(authorizedGet("/api/v1/admin/accounts", testerToken).statusCode()).isEqualTo(200);

    HttpResponse<String> revoked = send(HttpRequest.newBuilder(
        uri("/api/v1/admin/accounts/user-tester/roles/ADMIN"))
      .header("Authorization", "Bearer " + adminToken)
      .header("Content-Type", "application/json")
      .method("DELETE", HttpRequest.BodyPublishers.ofString("{\"reason\":\"remove support access\"}"))
      .build());
    assertThat(revoked.statusCode()).isEqualTo(200);
    assertThat(authorizedGet("/api/v1/admin/accounts", testerToken).statusCode()).isEqualTo(403);
    assertThat(jdbcTemplate.queryForList("""
      SELECT
        "action" || ':' || "operatorUserId" || ':' || "targetId" || ':' ||
        ("detailJson" ->> 'roleCode') || ':' || ("detailJson" ->> 'outcome')
      FROM "AuditLog"
      WHERE "targetType" = 'ACCOUNT' AND "targetId" = 'user-tester'
      ORDER BY "createdAt", "action"
      """, String.class)).containsExactly(
        "ACCOUNT_ROLE_ASSIGNED:user-admin:user-tester:ADMIN:ASSIGNED",
        "ACCOUNT_ROLE_REVOKED:user-admin:user-tester:ADMIN:REVOKED"
      );
  }

  @Test
  void refreshCookieCannotBeUsedFromAnUntrustedBrowserOrigin() throws Exception {
    HttpResponse<String> login = send(HttpRequest.newBuilder(uri("/api/v1/auth/login"))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(
        "{\"email\":\"tester@example.com\",\"password\":\"Tester123456!\"}",
        StandardCharsets.UTF_8
      ))
      .build());
    String setCookie = login.headers().firstValue("set-cookie").orElseThrow();
    assertThat(setCookie).contains("HttpOnly").contains("SameSite=Lax");

    HttpResponse<String> refresh = send(HttpRequest.newBuilder(uri("/api/v1/auth/refresh"))
      .header("Cookie", setCookie.substring(0, setCookie.indexOf(';')))
      .header("Origin", "https://attacker.example")
      .POST(HttpRequest.BodyPublishers.noBody())
      .build());

    assertThat(refresh.statusCode()).isEqualTo(403);
    JsonNode error = OBJECT_MAPPER.readTree(refresh.body());
    assertThat(error.at("/code").asText()).isEqualTo("FORBIDDEN");
    assertThat(error.at("/traceId").asText()).isNotBlank();
  }

  @Test
  void logoutRevokesSessionUsingTheHttpOnlyRefreshCookie() throws Exception {
    HttpResponse<String> login = send(HttpRequest.newBuilder(uri("/api/v1/auth/login"))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(
        "{\"email\":\"tester@example.com\",\"password\":\"Tester123456!\"}",
        StandardCharsets.UTF_8
      ))
      .build());
    String setCookie = login.headers().firstValue("set-cookie").orElseThrow();
    String refreshCookie = setCookie.substring(0, setCookie.indexOf(';'));

    HttpResponse<String> logout = send(HttpRequest.newBuilder(uri("/api/v1/auth/logout"))
      .header("Authorization", "Bearer expired-access-token")
      .header("Cookie", refreshCookie)
      .header("Origin", "http://localhost:5173")
      .POST(HttpRequest.BodyPublishers.noBody())
      .build());
    assertThat(logout.statusCode()).isEqualTo(200);
    assertThat(logout.headers().firstValue("set-cookie").orElseThrow()).contains("Max-Age=0");

    HttpResponse<String> refresh = send(HttpRequest.newBuilder(uri("/api/v1/auth/refresh"))
      .header("Cookie", refreshCookie)
      .header("Origin", "http://localhost:5173")
      .POST(HttpRequest.BodyPublishers.noBody())
      .build());
    assertThat(refresh.statusCode()).isEqualTo(401);
  }

  @Test
  void logoutRevokesBothPresentedAuthenticationSessionsWhenCredentialsDiffer() throws Exception {
    HttpResponse<String> firstLogin = loginResponse("tester@example.com", "Tester123456!");
    HttpResponse<String> secondLogin = loginResponse("tester@example.com", "Tester123456!");
    String firstSetCookie = firstLogin.headers().firstValue("set-cookie").orElseThrow();
    String firstRefreshCookie = firstSetCookie.substring(0, firstSetCookie.indexOf(';'));
    String secondAccessToken = OBJECT_MAPPER.readTree(secondLogin.body()).at("/data/accessToken").asText();

    HttpResponse<String> logout = send(HttpRequest.newBuilder(uri("/api/v1/auth/logout"))
      .header("Authorization", "Bearer " + secondAccessToken)
      .header("Cookie", firstRefreshCookie)
      .header("Origin", "http://localhost:5173")
      .POST(HttpRequest.BodyPublishers.noBody())
      .build());
    assertThat(logout.statusCode()).isEqualTo(200);

    HttpResponse<String> firstRefresh = send(HttpRequest.newBuilder(uri("/api/v1/auth/refresh"))
      .header("Cookie", firstRefreshCookie)
      .header("Origin", "http://localhost:5173")
      .POST(HttpRequest.BodyPublishers.noBody())
      .build());
    assertThat(firstRefresh.statusCode()).isEqualTo(401);
    assertThat(authorizedGet("/api/v1/auth/me", secondAccessToken).statusCode()).isEqualTo(401);
  }

  @Test
  void concurrentRefreshTokenReuseSucceedsExactlyOnce() throws Exception {
    HttpResponse<String> login = send(HttpRequest.newBuilder(uri("/api/v1/auth/login"))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(
        "{\"email\":\"tester@example.com\",\"password\":\"Tester123456!\"}",
        StandardCharsets.UTF_8
      ))
      .build());
    String setCookie = login.headers().firstValue("set-cookie").orElseThrow();
    String refreshCookie = setCookie.substring(0, setCookie.indexOf(';'));
    CountDownLatch start = new CountDownLatch(1);

    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      Future<Integer> first = executor.submit(() -> refreshStatusAfter(start, refreshCookie));
      Future<Integer> second = executor.submit(() -> refreshStatusAfter(start, refreshCookie));
      start.countDown();

      assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(200, 401);
    }
  }

  private URI uri(String path) {
    return URI.create("http://127.0.0.1:" + port + path);
  }

  private HttpResponse<String> send(HttpRequest request) throws Exception {
    return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
  }

  private String login(String email, String password) throws Exception {
    HttpResponse<String> response = loginResponse(email, password);
    assertThat(response.statusCode()).isEqualTo(200);
    return OBJECT_MAPPER.readTree(response.body()).at("/data/accessToken").asText();
  }

  private HttpResponse<String> loginResponse(String email, String password) throws Exception {
    return send(HttpRequest.newBuilder(uri("/api/v1/auth/login"))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(
        "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}",
        StandardCharsets.UTF_8
      ))
      .build());
  }

  private HttpResponse<String> register(String email, String password, String nickname) throws Exception {
    return send(HttpRequest.newBuilder(uri("/api/v1/auth/register"))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(
        "{\"email\":\"" + email + "\",\"password\":\"" + password + "\",\"nickname\":\"" + nickname + "\"}",
        StandardCharsets.UTF_8
      ))
      .build());
  }

  private HttpResponse<String> authorizedGet(String path, String accessToken) throws Exception {
    return send(HttpRequest.newBuilder(uri(path))
      .header("Authorization", "Bearer " + accessToken)
      .GET()
      .build());
  }

  private void publishFreeQuotaRevision() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    JsonNode revisions = OBJECT_MAPPER.readTree(authorizedGet(
      "/api/v1/admin/reference-data/revisions",
      adminToken
    ).body()).path("data");
    JsonNode quota = null;
    for (JsonNode revision : revisions) {
      if ("quota-free-r1".equals(revision.path("id").asText())) {
        quota = revision;
        break;
      }
    }
    assertThat(quota).isNotNull();
    String lifecycle = quota.path("lifecycle").asText();
    if ("DRAFT".equals(lifecycle)) {
      assertThat(authorizedJsonPost(
        "/api/v1/admin/quota-governance/revisions/quota-free-r1/validate",
        adminToken,
        "{\"reason\":\"prepare account access fixture\"}"
      ).statusCode()).isEqualTo(200);
      lifecycle = "VALIDATED";
    }
    if (!"ACTIVE".equals(lifecycle)) {
      assertThat(authorizedJsonPost(
        "/api/v1/admin/quota-governance/revisions/quota-free-r1/activate",
        adminToken,
        "{\"reason\":\"publish account access fixture\"}"
      ).statusCode()).isEqualTo(200);
    }
  }

  private HttpResponse<String> authorizedPost(String path, String accessToken) throws Exception {
    return send(HttpRequest.newBuilder(uri(path))
      .header("Authorization", "Bearer " + accessToken)
      .POST(HttpRequest.BodyPublishers.noBody())
      .build());
  }

  private HttpResponse<String> authorizedJsonPost(String path, String accessToken, String body) throws Exception {
    return send(HttpRequest.newBuilder(uri(path))
      .header("Authorization", "Bearer " + accessToken)
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
      .build());
  }

  private int refreshStatusAfter(CountDownLatch start, String refreshCookie) throws Exception {
    start.await();
    return send(HttpRequest.newBuilder(uri("/api/v1/auth/refresh"))
      .header("Cookie", refreshCookie)
      .header("Origin", "http://localhost:5173")
      .POST(HttpRequest.BodyPublishers.noBody())
      .build()).statusCode();
  }

  private String deliveryId(String email, MailDeliveryPurpose purpose) {
    return jdbcTemplate.queryForObject("""
      SELECT delivery."id"
      FROM "AccountMailDelivery" delivery
      JOIN "User" account ON account."id" = delivery."userId"
      WHERE account."email" = ? AND delivery."kind" = ?
      ORDER BY delivery."createdAt" DESC, delivery."id" DESC
      LIMIT 1
      """, String.class, email, purpose.name());
  }
}

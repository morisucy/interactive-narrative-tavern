package com.intavern.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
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

    awaitDeliveryStatus(accountId, "PERMANENT_FAILED");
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

  private void awaitDeliveryStatus(String accountId, String expected) throws Exception {
    long deadline = System.nanoTime() + java.time.Duration.ofSeconds(5).toNanos();
    while (System.nanoTime() < deadline) {
      String status = jdbcTemplate.queryForObject(
        "SELECT \"status\" FROM \"AccountMailDelivery\" WHERE \"userId\" = ? " +
          "ORDER BY \"createdAt\" DESC, \"id\" DESC LIMIT 1",
        String.class,
        accountId
      );
      if (expected.equals(status)) {
        return;
      }
      Thread.sleep(25);
    }
    throw new AssertionError("Verification Delivery did not reach " + expected);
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
}

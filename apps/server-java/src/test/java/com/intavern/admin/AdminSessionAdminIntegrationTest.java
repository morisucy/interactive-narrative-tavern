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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Player Support Authentication Session management on PostgreSQL: an operator
 * holding account.support.manage can list an account's sessions (never seeing
 * token material) and revoke a specific one, which writes an audit row. A
 * session that does not belong to the account cannot be revoked (404), and an
 * account without the Permission is denied (403).
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminSessionAdminIntegrationTest {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  private static final ObjectMapper JSON = new ObjectMapper();

  @LocalServerPort
  private int port;

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("intavern.test-console.enabled", () -> "true");
    registry.add("intavern.fixtures.enabled", () -> "true");
  }

  @Test
  void listsAndRevokesSessionsWithoutExposingTokenMaterial() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    login("user@example.com", "User123456!");
    String userId = accountIdByEmail(adminToken, "user@example.com");

    JsonNode sessions = data(get("/api/v1/admin/accounts/" + userId + "/sessions", adminToken));
    assertThat(sessions.isArray()).isTrue();
    assertThat(sessions.size()).isGreaterThanOrEqualTo(1);
    for (JsonNode session : sessions) {
      assertThat(session.has("sessionTokenHash")).isFalse();
      assertThat(session.has("refreshTokenHash")).isFalse();
    }
    JsonNode active = sessions.get(0);
    assertThat(active.at("/status").asText()).isEqualTo("ACTIVE");
    String sessionId = active.at("/sessionId").asText();

    JsonNode revoked = data(post(
      "/api/v1/admin/accounts/" + userId + "/sessions/" + sessionId + "/revoke",
      adminToken,
      "{\"reason\":\"suspicious login reported by player\"}"
    ));
    assertThat(revoked.at("/status").asText()).isEqualTo("REVOKED");

    JsonNode after = data(get("/api/v1/admin/accounts/" + userId + "/sessions", adminToken));
    for (JsonNode session : after) {
      if (sessionId.equals(session.at("/sessionId").asText())) {
        assertThat(session.at("/status").asText()).isEqualTo("REVOKED");
      }
    }

    JsonNode audit = data(get(
      "/api/v1/admin/audit-logs?action=ACCOUNT_SESSION_REVOKED&target=" + userId, adminToken
    ));
    assertThat(audit.at("/items").size()).isGreaterThanOrEqualTo(1);
    assertThat(audit.at("/items/0/detail").asText()).contains(sessionId);
  }

  @Test
  void returnsNotFoundRevokingSessionNotOwnedByAccount() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    login("user@example.com", "User123456!");
    String adminId = accountIdByEmail(adminToken, "admin@example.com");
    String userId = accountIdByEmail(adminToken, "user@example.com");

    JsonNode adminSessions = data(get("/api/v1/admin/accounts/" + adminId + "/sessions", adminToken));
    String adminSessionId = adminSessions.get(0).at("/sessionId").asText();

    HttpResponse<String> crossOwner = post(
      "/api/v1/admin/accounts/" + userId + "/sessions/" + adminSessionId + "/revoke",
      adminToken, "{\"reason\":\"mismatched owner\"}"
    );
    assertThat(crossOwner.statusCode()).isEqualTo(404);

    HttpResponse<String> unknown = post(
      "/api/v1/admin/accounts/" + userId + "/sessions/does-not-exist/revoke",
      adminToken, "{\"reason\":\"unknown session\"}"
    );
    assertThat(unknown.statusCode()).isEqualTo(404);
  }

  @Test
  void deniesSessionAccessWithoutSupportPermission() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    String playerToken = login("user@example.com", "User123456!");
    String userId = accountIdByEmail(adminToken, "user@example.com");

    assertThat(get("/api/v1/admin/accounts/" + userId + "/sessions", playerToken).statusCode())
      .isEqualTo(403);
  }

  private String accountIdByEmail(String adminToken, String email) throws Exception {
    JsonNode page = data(get("/api/v1/admin/accounts?limit=100", adminToken));
    for (JsonNode account : page.at("/items")) {
      if (email.equals(account.at("/email").asText())) {
        return account.at("/accountId").asText();
      }
    }
    throw new IllegalStateException("Missing fixture account " + email);
  }

  private String login(String email, String password) throws Exception {
    HttpResponse<String> response = post(
      "/api/v1/auth/login", null, "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"
    );
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return data(response).path("accessToken").asText();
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
    HttpRequest.Builder request = HttpRequest.newBuilder(uri(path));
    if (token != null) request.header("Authorization", "Bearer " + token);
    if (body == null) {
      request.POST(HttpRequest.BodyPublishers.noBody());
    } else {
      request.header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
    }
    return client().send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
  }

  private HttpClient client() {
    return HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
  }

  private URI uri(String path) {
    return URI.create("http://127.0.0.1:" + port + path);
  }
}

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
 * Content Governance / Player Support audit consumption on PostgreSQL: sensitive
 * commands append immutable "AuditLog" rows, and an operator holding audit.read
 * can query them by actor, target, action and time range with newest-first
 * paging. The projection carries only action metadata (never LLM raw content),
 * and an account without audit.read is denied.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminAuditLogQueryIntegrationTest {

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
  void exposesAuditTrailFilterableByActorTargetAndAction() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    String adminId = accountIdByEmail(adminToken, "admin@example.com");
    String targetId = accountIdByEmail(adminToken, "user@example.com");

    // Two sensitive commands each append one immutable AuditLog row.
    assertThat(put("/api/v1/admin/accounts/" + targetId + "/roles/TESTER", adminToken).statusCode())
      .isEqualTo(200);
    assertThat(delete("/api/v1/admin/accounts/" + targetId + "/roles/TESTER", adminToken).statusCode())
      .isEqualTo(200);

    JsonNode page = data(get("/api/v1/admin/audit-logs?target=" + targetId, adminToken));
    JsonNode items = page.at("/items");
    assertThat(items.isArray()).isTrue();
    assertThat(items.size()).isGreaterThanOrEqualTo(2);
    assertThat(page.at("/total").asLong()).isGreaterThanOrEqualTo(2);

    // Newest-first ordering: the revoke was issued after the assign.
    assertThat(items.get(0).at("/action").asText()).isEqualTo("ACCOUNT_ROLE_REVOKED");
    for (JsonNode entry : items) {
      assertThat(entry.at("/actorAccountId").asText()).isEqualTo(adminId);
      assertThat(entry.at("/targetType").asText()).isEqualTo("ACCOUNT");
      assertThat(entry.at("/targetId").asText()).isEqualTo(targetId);
      assertThat(entry.at("/traceId").asText()).isNotBlank();
      assertThat(entry.at("/createdAt").asText()).isNotBlank();
      // Detail is action metadata only; LLM raw content is kept out of AuditLog.
      assertThat(entry.at("/detail").asText()).contains("TESTER");
    }

    JsonNode assignedOnly = data(get(
      "/api/v1/admin/audit-logs?target=" + targetId + "&action=ACCOUNT_ROLE_ASSIGNED", adminToken
    ));
    assertThat(assignedOnly.at("/items").size()).isEqualTo(1);
    assertThat(assignedOnly.at("/items/0/action").asText()).isEqualTo("ACCOUNT_ROLE_ASSIGNED");

    JsonNode byActor = data(get(
      "/api/v1/admin/audit-logs?actor=" + adminId + "&target=" + targetId, adminToken
    ));
    assertThat(byActor.at("/items").size()).isGreaterThanOrEqualTo(2);
  }

  @Test
  void rejectsInvalidTimeRange() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");

    HttpResponse<String> badFormat = get("/api/v1/admin/audit-logs?from=not-a-timestamp", adminToken);
    assertThat(badFormat.statusCode()).isEqualTo(400);

    HttpResponse<String> invertedRange = get(
      "/api/v1/admin/audit-logs?from=2026-07-19T00:00:00Z&to=2026-07-18T00:00:00Z", adminToken
    );
    assertThat(invertedRange.statusCode()).isEqualTo(400);
  }

  @Test
  void deniesAuditQueryForAccountsWithoutAuditRead() throws Exception {
    String playerToken = login("user@example.com", "User123456!");

    HttpResponse<String> denied = get("/api/v1/admin/audit-logs", playerToken);

    assertThat(denied.statusCode()).isEqualTo(403);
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

  private HttpResponse<String> put(String path, String token) throws Exception {
    HttpRequest.Builder request = HttpRequest.newBuilder(uri(path));
    if (token != null) request.header("Authorization", "Bearer " + token);
    return client().send(
      request.header("Content-Type", "application/json")
        .PUT(HttpRequest.BodyPublishers.ofString("{\"reason\":\"audit integration test\"}")).build(),
      HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
    );
  }

  private HttpResponse<String> delete(String path, String token) throws Exception {
    HttpRequest.Builder request = HttpRequest.newBuilder(uri(path));
    if (token != null) request.header("Authorization", "Bearer " + token);
    return client().send(
      request.header("Content-Type", "application/json")
        .method("DELETE", HttpRequest.BodyPublishers.ofString("{\"reason\":\"audit integration test\"}")).build(),
      HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
    );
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

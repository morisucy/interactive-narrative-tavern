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
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminAccountMailJobDiagnosticsIntegrationTest {

  private static final String PATH = "/api/v1/admin/operations/account-mail-jobs";
  private static final ObjectMapper JSON = new ObjectMapper();

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  @LocalServerPort
  private int port;

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("intavern.fixtures.enabled", () -> "true");
    registry.add("intavern.test-console.enabled", () -> "true");
    registry.add("intavern.reference-data.import-enabled", () -> "false");
    registry.add("intavern.runtime.role", () -> "API");
    registry.add("intavern.mail-job.runner.enabled", () -> "true");
  }

  @Test
  void exposesAuthorizedReadOnlyDiagnosticsWithoutSensitiveJobData() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    String playerToken = login("user@example.com", "User123456!");
    HttpResponse<String> registered = post(
      "/api/v1/auth/register",
      null,
      """
        {
          "email":"diagnostics-%s@example.com",
          "password":"Password123!",
          "nickname":"diagnostics"
        }
        """.formatted(UUID.randomUUID())
    );
    assertThat(registered.statusCode()).as(registered.body()).isEqualTo(200);

    assertThat(get(PATH, null).statusCode()).isEqualTo(401);
    assertThat(get(PATH, playerToken).statusCode()).isEqualTo(403);

    HttpResponse<String> response = get(PATH, adminToken);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    JsonNode diagnostics = data(response);
    assertThat(diagnostics.path("runtimeRole").asText()).isEqualTo("API");
    assertThat(diagnostics.path("runnerConfiguredEnabled").asBoolean()).isTrue();
    assertThat(diagnostics.path("roleAllowsConsumption").asBoolean()).isFalse();
    assertThat(diagnostics.path("runnerExpectedActive").asBoolean()).isFalse();
    assertThat(diagnostics.path("totalCount").asLong()).isEqualTo(1);
    assertThat(diagnostics.path("backlogCount").asLong()).isEqualTo(1);
    assertThat(diagnostics.path("dueCount").asLong()).isEqualTo(1);
    assertThat(diagnostics.path("scheduledRetryCount").asLong()).isZero();
    assertThat(diagnostics.path("runningCount").asLong()).isZero();
    assertThat(diagnostics.path("expiredLeaseCount").asLong()).isZero();
    assertThat(diagnostics.path("deadLetterCount").asLong()).isZero();
    assertThat(diagnostics.path("reconciliationRequiredCount").asLong()).isZero();
    assertThat(diagnostics.path("completedCount").asLong()).isZero();
    assertThat(diagnostics.path("observedAt").asText()).isNotBlank();
    assertThat(diagnostics.path("nextAttemptAt").asText()).isNotBlank();
    assertThat(diagnostics.toString()).doesNotContain(
      "leaseOwner",
      "ciphertext",
      "recipient",
      "rawToken",
      "tokenReferenceId"
    );
  }

  private String login(String email, String password) throws Exception {
    HttpResponse<String> response = post(
      "/api/v1/auth/login",
      null,
      "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"
    );
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return data(response).path("accessToken").asText();
  }

  private JsonNode data(HttpResponse<String> response) throws Exception {
    return JSON.readTree(response.body()).path("data");
  }

  private HttpResponse<String> get(String path, String token) throws Exception {
    HttpRequest.Builder request = HttpRequest.newBuilder(uri(path));
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    return client().send(request.GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
  }

  private HttpResponse<String> post(String path, String token, String body) throws Exception {
    HttpRequest.Builder request = HttpRequest.newBuilder(uri(path));
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    request.header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
    return client().send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
  }

  private HttpClient client() {
    return HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
  }

  private URI uri(String path) {
    return URI.create("http://127.0.0.1:" + port + path);
  }
}

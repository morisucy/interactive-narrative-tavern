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
 * Player Support Adventure/Attempt diagnostics on PostgreSQL: an authorized
 * operator can read the persisted Generation Attempt facts (status, timing,
 * pinned versions, quota, failure code, provider-request count) for any
 * Adventure, LLM raw content (prompt snapshot / failure message) is never
 * exposed, an account without adventure.read is denied, and an unknown
 * Adventure returns 404.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminAdventureAttemptsIntegrationTest {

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
  void exposesAttemptDiagnosticsWithoutLeakingRawContent() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    publishInitialConfiguration(adminToken);
    activateScenario(adminToken, "fake-llm-success");
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Diag-Mira");

    JsonNode opening = data(post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"diag-opening-1\",\"expectedVersion\":0}"
    ));
    assertThat(opening.at("/status").asText()).isEqualTo("SUCCEEDED");
    String choiceId = opening.at("/adventure/snapshot/choices/0/choiceId").asText();

    activateScenario(adminToken, "fake-llm-failure");
    JsonNode failed = data(post(
      "/api/v1/adventures/" + adventureId + "/intents",
      playerToken,
      "{\"commandId\":\"diag-choice-1\",\"expectedVersion\":1,\"choiceId\":\"" + choiceId + "\"}"
    ));
    assertThat(failed.at("/status").asText()).isEqualTo("FAILED");

    HttpResponse<String> response = get("/api/v1/admin/adventures/" + adventureId + "/attempts", adminToken);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    JsonNode attempts = data(response);
    assertThat(attempts.isArray()).isTrue();
    assertThat(attempts.size()).isEqualTo(2);

    JsonNode openingDiag = attempts.get(0);
    assertThat(openingDiag.at("/kind").asText()).isEqualTo("OPENING");
    assertThat(openingDiag.at("/status").asText()).isEqualTo("SUCCEEDED");
    assertThat(openingDiag.at("/expectedVersion").asInt()).isZero();
    assertThat(openingDiag.at("/modelProfileRevisionId").asText()).isEqualTo("model-profile-standard-local-r1");
    assertThat(openingDiag.at("/generationPolicyReleaseId").asText()).isEqualTo("generation-policy-baseline-r1");
    assertThat(openingDiag.at("/reservationStatus").asText()).isEqualTo("SETTLED");
    assertThat(openingDiag.at("/durationMs").isNumber()).isTrue();

    JsonNode choiceDiag = attempts.get(1);
    assertThat(choiceDiag.at("/kind").asText()).isEqualTo("CHOICE");
    assertThat(choiceDiag.at("/status").asText()).isEqualTo("FAILED");
    assertThat(choiceDiag.at("/failureCode").asText()).isEqualTo("MODEL_FAILURE");
    assertThat(choiceDiag.at("/reservationStatus").asText()).isEqualTo("RELEASED");

    // LLM raw content is never projected through the support diagnostics.
    for (JsonNode diag : attempts) {
      assertThat(diag.has("promptSnapshot")).isFalse();
      assertThat(diag.has("failureMessage")).isFalse();
    }
  }

  @Test
  void deniesDiagnosticsForAccountsWithoutAdventureRead() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    publishInitialConfiguration(adminToken);
    activateScenario(adminToken, "fake-llm-success");
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Diag-Denied");
    assertThat(post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"diag-denied-1\",\"expectedVersion\":0}"
    ).statusCode()).isEqualTo(200);

    HttpResponse<String> denied = get("/api/v1/admin/adventures/" + adventureId + "/attempts", playerToken);

    assertThat(denied.statusCode()).isEqualTo(403);
  }

  @Test
  void returnsNotFoundForAnUnknownAdventure() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");

    HttpResponse<String> response = get(
      "/api/v1/admin/adventures/does-not-exist/attempts", adminToken
    );

    assertThat(response.statusCode()).isEqualTo(404);
  }

  private void publishInitialConfiguration(String adminToken) throws Exception {
    publishRevision(adminToken, "WORLD_REVISION", "world-emberfall-r1");
    publishRevision(adminToken, "MODEL_PROFILE_REVISION", "model-profile-standard-local-r1");
    publishRevision(adminToken, "GENERATION_POLICY_RELEASE", "generation-policy-baseline-r1");
    publishRevision(adminToken, "QUOTA_PLAN_REVISION", "quota-free-r1");
  }

  private void activateScenario(String adminToken, String code) throws Exception {
    assertThat(post(
      "/api/v1/admin/test-console/scenarios/" + code,
      adminToken,
      "{\"scope\":\"user-normal\",\"ttlSeconds\":120}"
    ).statusCode()).isEqualTo(200);
  }

  private String createDraft(String playerToken, String characterName) throws Exception {
    HttpResponse<String> created = post(
      "/api/v1/adventures",
      playerToken,
      """
        {
          "worldRevisionId":"world-emberfall-r1",
          "modelProfileCode":"STANDARD_LOCAL",
          "character":{
            "name":"%s","className":"Wayfarer","bio":"A courier from the northern road.",
            "attributes":{"insight":3,"resolve":4,"vitality":3},"talentIds":[]
          }
        }
        """.formatted(characterName)
    );
    assertThat(created.statusCode()).as(created.body()).isEqualTo(200);
    return data(created).at("/adventureId").asText();
  }

  private void publishRevision(String adminToken, String kind, String id) throws Exception {
    JsonNode revisions = data(get("/api/v1/admin/reference-data/revisions", adminToken));
    JsonNode revision = null;
    for (JsonNode candidate : revisions) {
      if (id.equals(candidate.path("id").asText())) {
        revision = candidate;
        break;
      }
    }
    assertThat(revision).as("Missing configuration revision %s", id).isNotNull();
    String lifecycle = revision.path("lifecycle").asText();
    String pathKind = kind.toLowerCase().replace('_', '-');
    if ("DRAFT".equals(lifecycle)) {
      assertThat(post(
        "/api/v1/admin/reference-data/revisions/" + pathKind + "/" + id + "/validate", adminToken, null
      ).statusCode()).isEqualTo(200);
      lifecycle = "VALIDATED";
    }
    if (!"ACTIVE".equals(lifecycle)) {
      assertThat(post(
        "/api/v1/admin/reference-data/revisions/" + pathKind + "/" + id + "/activate", adminToken, null
      ).statusCode()).isEqualTo(200);
    }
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

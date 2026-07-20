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
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.jdbc.core.JdbcTemplate;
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

    HttpResponse<String> adventureResponse = get(
      "/api/v1/admin/adventures/" + adventureId,
      adminToken
    );
    assertThat(adventureResponse.statusCode()).as(adventureResponse.body()).isEqualTo(200);
    assertThat(data(adventureResponse).path("id").asText()).isEqualTo(adventureId);
    assertThat(data(adventureResponse).path("characterName").asText()).isEqualTo("Diag-Mira");

    HttpResponse<String> turnsResponse = get(
      "/api/v1/admin/adventures/" + adventureId + "/turns", adminToken
    );
    assertThat(turnsResponse.statusCode()).as(turnsResponse.body()).isEqualTo(200);
    JsonNode turns = data(turnsResponse);
    assertThat(turns).hasSize(1);
    assertThat(turns.at("/0/turnNo").asInt()).isEqualTo(1);
    assertThat(turns.at("/0/actionType").asText()).isEqualTo("OPENING");
    assertThat(turns.at("/0/generationAttemptId").asText()).isEqualTo(openingDiag.at("/attemptId").asText());
    assertThat(turns.at("/0/promptVersion").asText()).isNotBlank();
    assertThat(turns.at("/0/ruleVersion").asText()).isNotBlank();
    assertThat(turns.toString()).doesNotContain("storyText", "rawLlmResponseJson", "ruleFactsJson");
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
    assertThat(get("/api/v1/admin/adventures/" + adventureId, playerToken).statusCode()).isEqualTo(403);
    assertThat(get("/api/v1/admin/adventures/" + adventureId + "/turns", playerToken).statusCode()).isEqualTo(403);
  }

  @Test
  void returnsNotFoundForAnUnknownAdventure() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");

    HttpResponse<String> response = get(
      "/api/v1/admin/adventures/does-not-exist/attempts", adminToken
    );

    assertThat(response.statusCode()).isEqualTo(404);
    assertThat(get("/api/v1/admin/adventures/does-not-exist", adminToken).statusCode()).isEqualTo(404);
  }

  @Test
  void supportCanCancelAnActiveAttemptThroughTheDomainCommand() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    publishInitialConfiguration(adminToken);
    activateScenario(adminToken, "fake-llm-success");
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Diag-Cancel");
    JsonNode opening = data(post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"diag-cancel-opening\",\"expectedVersion\":0}"
    ));
    String choiceId = opening.at("/adventure/snapshot/choices/0/choiceId").asText();

    activateScenario(adminToken, "fake-llm-slow");
    CompletableFuture<HttpResponse<String>> running = CompletableFuture.supplyAsync(() -> {
      try {
        return post(
          "/api/v1/adventures/" + adventureId + "/intents",
          playerToken,
          "{\"commandId\":\"diag-cancel-intent\",\"expectedVersion\":1,\"choiceId\":\"" + choiceId + "\"}"
        );
      } catch (Exception exception) {
        throw new CompletionException(exception);
      }
    });
    awaitAttempt(adventureId, "diag-cancel-intent");

    assertThat(post(
      "/api/v1/admin/adventures/" + adventureId
        + "/attempts/by-command/diag-cancel-intent/cancellation",
      null,
      "{\"reason\":\"must be authenticated\"}"
    ).statusCode()).isEqualTo(401);
    assertThat(post(
      "/api/v1/admin/adventures/" + adventureId
        + "/attempts/by-command/diag-cancel-intent/cancellation",
      playerToken,
      "{\"reason\":\"must be support\"}"
    ).statusCode()).isEqualTo(403);

    HttpResponse<String> cancelled = post(
      "/api/v1/admin/adventures/" + adventureId + "/attempts/by-command/diag-cancel-intent/cancellation",
      adminToken,
      "{\"reason\":\"player requested support cancellation INTAVERN-16\"}"
    );
    assertThat(cancelled.statusCode()).as(cancelled.body()).isEqualTo(200);
    assertThat(data(cancelled).path("status").asText()).isEqualTo("CANCELLED");
    assertThat(data(running.join()).path("status").asText()).isIn("STARTED", "CANCELLED");
    assertThat(jdbcTemplate.queryForMap("""
      SELECT attempt."status", reservation."status" AS "reservationStatus"
      FROM "GenerationAttempt" attempt
      JOIN "QuotaReservation" reservation ON reservation."attemptId" = attempt."id"
      WHERE attempt."adventureId" = ? AND attempt."commandId" = 'diag-cancel-intent'
      """, adventureId)).containsEntry("status", "CANCELLED").containsEntry("reservationStatus", "RELEASED");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AuditLog\" WHERE \"action\" = 'GENERATION_ATTEMPT_CANCELLED_BY_SUPPORT' AND \"targetId\" = ?",
      Integer.class,
      adventureId
    )).isEqualTo(1);
    Map<String, Object> audit = jdbcTemplate.queryForMap(
      "SELECT \"operatorUserId\", \"requestId\", \"detailJson\"::text AS detail FROM \"AuditLog\" "
        + "WHERE \"action\" = 'GENERATION_ATTEMPT_CANCELLED_BY_SUPPORT' AND \"targetId\" = ?",
      adventureId
    );
    assertThat(audit.get("operatorUserId")).isEqualTo(accountIdByEmail("admin@example.com"));
    assertThat(audit.get("requestId")).asString().isNotBlank();
    assertThat(audit.get("detail")).asString()
      .contains("support cancellation", "CANCELLED", "attemptId=");
  }

  private void awaitAttempt(String adventureId, String commandId) throws Exception {
    InstantDeadline deadline = new InstantDeadline(Duration.ofSeconds(10));
    while (!deadline.expired()) {
      Integer count = jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM \"GenerationAttempt\" WHERE \"adventureId\" = ? AND \"commandId\" = ? AND \"status\" = 'STARTED'",
        Integer.class,
        adventureId,
        commandId
      );
      if (count != null && count > 0) return;
      Thread.sleep(25);
    }
    throw new AssertionError("Active Generation Attempt did not appear");
  }

  private String accountIdByEmail(String email) {
    return jdbcTemplate.queryForObject("SELECT \"id\" FROM \"User\" WHERE \"email\" = ?", String.class, email);
  }

  private static final class InstantDeadline {
    private final long expiresAt = System.nanoTime();
    private final long durationNanos;

    private InstantDeadline(Duration duration) {
      this.durationNanos = duration.toNanos();
    }

    private boolean expired() {
      return System.nanoTime() - expiresAt >= durationNanos;
    }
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
    if ("QUOTA_PLAN_REVISION".equals(kind)) {
      publishQuotaRevision(adminToken, id, lifecycle);
      return;
    }
    if ("MODEL_PROFILE_REVISION".equals(kind) || "GENERATION_POLICY_RELEASE".equals(kind)) {
      publishGenerationRevision(adminToken, kind, id, lifecycle);
      return;
    }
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

  private void publishGenerationRevision(String token, String kind, String id, String lifecycle) throws Exception {
    String resource = "MODEL_PROFILE_REVISION".equals(kind)
      ? "model-profile-revisions" : "generation-policy-releases";
    if ("DRAFT".equals(lifecycle)) {
      assertThat(post("/api/v1/admin/generation-governance/" + resource + "/" + id + "/validate", token,
        "{\"reason\":\"prepare attempt diagnostics fixture\"}").statusCode()).isEqualTo(200);
      lifecycle = "VALIDATED";
    }
    if ("VALIDATED".equals(lifecycle) || "RETIRED".equals(lifecycle)) {
      String action = "RETIRED".equals(lifecycle) ? "reactivate" : "activate";
      assertThat(post("/api/v1/admin/generation-governance/" + resource + "/" + id + "/" + action, token,
        "{\"reason\":\"publish attempt diagnostics fixture\"}").statusCode()).isEqualTo(200);
    }
  }

  private void publishQuotaRevision(String adminToken, String id, String lifecycle) throws Exception {
    if ("DRAFT".equals(lifecycle)) {
      assertThat(post("/api/v1/admin/quota-governance/revisions/" + id + "/validate", adminToken,
        "{\"reason\":\"prepare attempt diagnostics fixture\"}").statusCode()).isEqualTo(200);
      lifecycle = "VALIDATED";
    }
    if ("VALIDATED".equals(lifecycle) || "RETIRED".equals(lifecycle)) {
      String action = "RETIRED".equals(lifecycle) ? "reactivate" : "activate";
      assertThat(post("/api/v1/admin/quota-governance/revisions/" + id + "/" + action, adminToken,
        "{\"reason\":\"publish attempt diagnostics fixture\"}").statusCode()).isEqualTo(200);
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

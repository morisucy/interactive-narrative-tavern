package com.intavern.adventure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.common.api.ApiResponseFactory;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Verifies the resumable Generation Attempt SSE projection: the stream only
 * attaches to an existing persisted Attempt, never starts work or cancels on
 * disconnect, honours the {@code lastEventId} cursor, and enforces ownership.
 * This is an Attempt status/progress stream, not token-level provider chunking.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdventureAttemptStreamIntegrationTest {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

  @LocalServerPort
  private int port;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @SpyBean
  private ApiResponseFactory apiResponseFactory;

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("intavern.test-console.enabled", () -> "true");
    registry.add("intavern.fixtures.enabled", () -> "true");
  }

  @Test
  void streamsTerminalAttemptSnapshotAndDoneWithoutCreatingAdditionalWork() throws Exception {
    publishInitialConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    activateScenario(adminToken, "fake-llm-success");
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Stream-Mira");
    assertThat(post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"stream-opening-1\",\"expectedVersion\":0}"
    ).statusCode()).isEqualTo(200);
    awaitAttemptStatus(playerToken, adventureId, "stream-opening-1", "SUCCEEDED");

    int attemptsBefore = count("SELECT COUNT(*) FROM \"GenerationAttempt\" WHERE \"adventureId\" = ?", adventureId);
    int turnsBefore = count("SELECT COUNT(*) FROM \"GameTurn\" WHERE \"sessionId\" = ?", adventureId);

    List<SseEvent> events = readStream(
      "/api/v1/adventures/" + adventureId + "/attempts/by-command/stream-opening-1/stream",
      playerToken
    );

    assertThat(events).isNotEmpty();
    SseEvent terminal = events.get(events.size() - 1);
    assertThat(terminal.event()).isEqualTo("done");
    JsonNode donePayload = OBJECT_MAPPER.readTree(terminal.data());
    assertThat(donePayload.at("/status").asText()).isEqualTo("SUCCEEDED");
    assertThat(donePayload.at("/adventure/version").asInt()).isEqualTo(1);
    assertThat(donePayload.at("/adventure/turns").size()).isEqualTo(1);
    assertThat(events.get(0).event()).isEqualTo("attempt");
    assertThat(OBJECT_MAPPER.readTree(events.get(0).data()).at("/status").asText()).isEqualTo("SUCCEEDED");

    // The stream is a read-only projection: no new Attempt or Turn is created.
    assertThat(count("SELECT COUNT(*) FROM \"GenerationAttempt\" WHERE \"adventureId\" = ?", adventureId))
      .isEqualTo(attemptsBefore);
    assertThat(count("SELECT COUNT(*) FROM \"GameTurn\" WHERE \"sessionId\" = ?", adventureId))
      .isEqualTo(turnsBefore);
  }

  @Test
  void resumesEventNumberingFromTheLastEventIdCursor() throws Exception {
    publishInitialConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    activateScenario(adminToken, "fake-llm-success");
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Cursor-Mira");
    assertThat(post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"stream-cursor-1\",\"expectedVersion\":0}"
    ).statusCode()).isEqualTo(200);
    awaitAttemptStatus(playerToken, adventureId, "stream-cursor-1", "SUCCEEDED");

    List<SseEvent> events = readStream(
      "/api/v1/adventures/" + adventureId + "/attempts/by-command/stream-cursor-1/stream?lastEventId=5",
      playerToken
    );

    assertThat(events).isNotEmpty();
    assertThat(events.get(0).id()).isEqualTo("6");
    assertThat(events.get(0).event()).isEqualTo("attempt");
    assertThat(events.get(events.size() - 1).event()).isEqualTo("done");
    assertThat(events.get(events.size() - 1).id()).isEqualTo("7");
  }

  @Test
  void rejectsStreamForAnUnknownCommand() throws Exception {
    publishInitialConfiguration();
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Unknown-Command-Mira");

    HttpResponse<String> response = get(
      "/api/v1/adventures/" + adventureId + "/attempts/by-command/no-such-command/stream",
      playerToken
    );

    assertThat(response.statusCode()).isEqualTo(404);
    assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
      value -> assertThat(value).startsWith("application/json")
    );
    assertThat(OBJECT_MAPPER.readTree(response.body()).at("/code").asText()).isEqualTo("NOT_FOUND");
  }

  @Test
  void hidesTheStreamFromOtherAccounts() throws Exception {
    publishInitialConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    activateScenario(adminToken, "fake-llm-success");
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Owned-Stream-Mira");
    assertThat(post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"owned-stream-1\",\"expectedVersion\":0}"
    ).statusCode()).isEqualTo(200);
    awaitAttemptStatus(playerToken, adventureId, "owned-stream-1", "SUCCEEDED");

    HttpResponse<String> hidden = get(
      "/api/v1/adventures/" + adventureId + "/attempts/by-command/owned-stream-1/stream",
      adminToken
    );

    assertThat(hidden.statusCode()).isIn(403, 404);
  }

  @Test
  void streamDisconnectDoesNotCancelOrDispatchTheCommittedStreamToJsonAdvice() throws Exception {
    publishInitialConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    assertThat(post(
      "/api/v1/admin/test-console/scenarios/fake-llm-slow",
      adminToken,
      "{\"scope\":\"user-normal\",\"ttlSeconds\":60,\"parameters\":{\"delayMs\":\"1200\"}}"
    ).statusCode()).isEqualTo(200);
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Stream-Disconnect-Mira");

    // Drive generation with a concurrent opening command (the stream never starts work).
    CompletableFuture<HttpResponse<String>> opening = CompletableFuture.supplyAsync(() -> {
      try {
        return post(
          "/api/v1/adventures/" + adventureId + "/opening-attempts",
          playerToken,
          "{\"commandId\":\"stream-disconnect-1\",\"expectedVersion\":0}"
        );
      } catch (Exception exception) {
        throw new CompletionException(exception);
      }
    });
    awaitDatabaseRow(
      "SELECT COUNT(*) FROM \"GenerationAttempt\" WHERE \"adventureId\" = ? AND \"commandId\" = 'stream-disconnect-1'",
      adventureId
    );

    // Attach a stream to the STARTED attempt and then abruptly disconnect it.
    String streamTraceId = "stream-disconnect-trace-1";
    HttpRequest streamRequest = HttpRequest.newBuilder(
      uri("/api/v1/adventures/" + adventureId + "/attempts/by-command/stream-disconnect-1/stream")
    ).header("Authorization", "Bearer " + playerToken)
      .header("Accept", "text/event-stream")
      .header("X-Trace-Id", streamTraceId)
      .timeout(Duration.ofSeconds(10))
      .GET()
      .build();
    HttpResponse<InputStream> streamed = client().send(
      streamRequest, HttpResponse.BodyHandlers.ofInputStream()
    );
    assertThat(streamed.statusCode()).isEqualTo(200);
    assertThat(streamed.headers().firstValue("Content-Type")).hasValueSatisfying(
      value -> assertThat(value).startsWith("text/event-stream")
    );
    try (InputStream body = streamed.body()) {
      String firstEvent = CompletableFuture.supplyAsync(() -> readFirstEvent(body))
        .get(5, TimeUnit.SECONDS);
      assertThat(firstEvent).contains("event:attempt");
    }

    // The opening command still commits exactly one Turn: disconnect never cancels.
    HttpResponse<String> completed = opening.join();
    assertThat(completed.statusCode()).isEqualTo(200);
    JsonNode result = OBJECT_MAPPER.readTree(completed.body()).at("/data");
    assertThat(result.at("/status").asText()).isEqualTo("SUCCEEDED");

    JsonNode recovered = awaitAttemptStatus(playerToken, adventureId, "stream-disconnect-1", "SUCCEEDED");
    assertThat(recovered.at("/adventure/version").asInt()).isEqualTo(1);
    assertThat(recovered.at("/adventure/turns").size()).isEqualTo(1);
    assertThat(recovered.at("/cancellationRequestedAt").isMissingNode()
      || recovered.at("/cancellationRequestedAt").isNull()).isTrue();
    assertThat(count("SELECT COUNT(*) FROM \"GameTurn\" WHERE \"sessionId\" = ?", adventureId)).isEqualTo(1);
    verify(apiResponseFactory, after(3_000).never()).failure(
      anyString(), anyString(), eq(streamTraceId)
    );
  }

  // --- SSE reading -----------------------------------------------------------

  private record SseEvent(String id, String event, String data) {
  }

  private List<SseEvent> readStream(String path, String token) throws Exception {
    HttpRequest request = HttpRequest.newBuilder(uri(path))
      .header("Authorization", "Bearer " + token)
      .header("Accept", "text/event-stream")
      .timeout(Duration.ofSeconds(30))
      .GET()
      .build();
    HttpResponse<String> response = client().send(
      request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
    );
    assertThat(response.statusCode()).isEqualTo(200);
    return parseSse(response.body());
  }

  private List<SseEvent> parseSse(String body) {
    List<SseEvent> events = new ArrayList<>();
    for (String block : body.split("\\R\\R")) {
      String id = null;
      String event = null;
      StringBuilder data = new StringBuilder();
      boolean present = false;
      for (String line : block.split("\\R")) {
        if (line.startsWith("id:")) {
          id = line.substring(3).trim();
          present = true;
        } else if (line.startsWith("event:")) {
          event = line.substring(6).trim();
          present = true;
        } else if (line.startsWith("data:")) {
          if (data.length() > 0) {
            data.append('\n');
          }
          data.append(line.substring(5).trim());
          present = true;
        }
      }
      if (present) {
        events.add(new SseEvent(id, event, data.toString()));
      }
    }
    return events;
  }

  private String readFirstEvent(InputStream body) {
    try {
      BufferedReader reader = new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8));
      StringBuilder event = new StringBuilder();
      String line;
      while ((line = reader.readLine()) != null) {
        if (line.isEmpty() && event.length() > 0) {
          return event.toString();
        }
        event.append(line).append('\n');
      }
      throw new AssertionError("SSE response ended before the first event");
    } catch (IOException exception) {
      throw new CompletionException(exception);
    }
  }

  // --- shared harness --------------------------------------------------------

  private void publishInitialConfiguration() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    publishRevision(adminToken, "WORLD_REVISION", "world-emberfall-r1");
    publishRevision(adminToken, "MODEL_PROFILE_REVISION", "model-profile-standard-local-r1");
    publishRevision(adminToken, "GENERATION_POLICY_RELEASE", "generation-policy-baseline-r1");
    publishRevision(adminToken, "QUOTA_PLAN_REVISION", "quota-free-r1");
  }

  private void activateScenario(String adminToken, String code) throws Exception {
    assertThat(post(
      "/api/v1/admin/test-console/scenarios/" + code,
      adminToken,
      "{\"scope\":\"user-normal\",\"ttlSeconds\":60}"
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
            "name":"%s",
            "className":"Wayfarer",
            "bio":"A courier from the northern road.",
            "attributes":{"insight":3,"resolve":4,"vitality":3},
          "talentIds":[]
          }
        }
        """.formatted(characterName)
    );
    assertThat(created.statusCode()).isEqualTo(200);
    return OBJECT_MAPPER.readTree(created.body()).at("/data/adventureId").asText();
  }

  private JsonNode awaitAttemptStatus(
    String playerToken,
    String adventureId,
    String commandId,
    String expectedStatus
  ) throws Exception {
    for (int attempt = 0; attempt < 200; attempt++) {
      HttpResponse<String> response = get(
        "/api/v1/adventures/" + adventureId + "/attempts/by-command/" + commandId,
        playerToken
      );
      if (response.statusCode() == 200) {
        JsonNode result = OBJECT_MAPPER.readTree(response.body()).at("/data");
        if (expectedStatus.equals(result.at("/status").asText())) {
          return result;
        }
      }
      Thread.sleep(25);
    }
    throw new AssertionError("Generation Attempt did not reach " + expectedStatus);
  }

  private void awaitDatabaseRow(String sql, String id) throws InterruptedException {
    long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
    while (System.nanoTime() < deadline) {
      Integer value = jdbcTemplate.queryForObject(sql, Integer.class, id);
      if (value != null && value > 0) {
        return;
      }
      Thread.sleep(20);
    }
    throw new AssertionError("Timed out waiting for persisted generation state");
  }

  private int count(String sql, String id) {
    Integer value = jdbcTemplate.queryForObject(sql, Integer.class, id);
    return value == null ? 0 : value;
  }

  private void publishRevision(String adminToken, String kind, String id) throws Exception {
    JsonNode revisions = OBJECT_MAPPER.readTree(get(
      "/api/v1/admin/reference-data/revisions",
      adminToken
    ).body()).at("/data");
    JsonNode revision = null;
    for (JsonNode candidate : revisions) {
      if (id.equals(candidate.path("id").asText())) {
        revision = candidate;
        break;
      }
    }
    if (revision == null) {
      throw new AssertionError("Missing configuration revision " + id);
    }
    if ("QUOTA_PLAN_REVISION".equals(kind)) {
      publishQuotaRevision(adminToken, id, revision.path("lifecycle").asText());
      return;
    }
    if ("MODEL_PROFILE_REVISION".equals(kind) || "GENERATION_POLICY_RELEASE".equals(kind)) {
      publishGenerationRevision(adminToken, kind, id, revision.path("lifecycle").asText());
      return;
    }
    String pathKind = kind.toLowerCase().replace('_', '-');
    if ("DRAFT".equals(revision.path("lifecycle").asText())) {
      assertThat(post(
        "/api/v1/admin/reference-data/revisions/" + pathKind + "/" + id + "/validate",
        adminToken,
        null
      ).statusCode()).isEqualTo(200);
    }
    if (!"ACTIVE".equals(revision.path("lifecycle").asText())) {
      assertThat(post(
        "/api/v1/admin/reference-data/revisions/" + pathKind + "/" + id + "/activate",
        adminToken,
        null
      ).statusCode()).isEqualTo(200);
    }
  }

  private void publishGenerationRevision(String token, String kind, String id, String lifecycle) throws Exception {
    String resource = "MODEL_PROFILE_REVISION".equals(kind)
      ? "model-profile-revisions" : "generation-policy-releases";
    if ("DRAFT".equals(lifecycle)) {
      assertThat(post("/api/v1/admin/generation-governance/" + resource + "/" + id + "/validate", token,
        "{\"reason\":\"prepare attempt stream fixture\"}").statusCode()).isEqualTo(200);
      lifecycle = "VALIDATED";
    }
    if ("VALIDATED".equals(lifecycle) || "RETIRED".equals(lifecycle)) {
      String action = "RETIRED".equals(lifecycle) ? "reactivate" : "activate";
      assertThat(post("/api/v1/admin/generation-governance/" + resource + "/" + id + "/" + action, token,
        "{\"reason\":\"publish attempt stream fixture\"}").statusCode()).isEqualTo(200);
    }
  }

  private void publishQuotaRevision(String adminToken, String id, String lifecycle) throws Exception {
    if ("DRAFT".equals(lifecycle)) {
      assertThat(post("/api/v1/admin/quota-governance/revisions/" + id + "/validate", adminToken,
        "{\"reason\":\"prepare attempt stream fixture\"}").statusCode()).isEqualTo(200);
      lifecycle = "VALIDATED";
    }
    if ("VALIDATED".equals(lifecycle) || "RETIRED".equals(lifecycle)) {
      String action = "RETIRED".equals(lifecycle) ? "reactivate" : "activate";
      assertThat(post("/api/v1/admin/quota-governance/revisions/" + id + "/" + action, adminToken,
        "{\"reason\":\"publish attempt stream fixture\"}").statusCode()).isEqualTo(200);
    }
  }

  private String login(String email, String password) throws Exception {
    HttpResponse<String> response = post(
      "/api/v1/auth/login",
      null,
      "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"
    );
    assertThat(response.statusCode()).isEqualTo(200);
    return OBJECT_MAPPER.readTree(response.body()).at("/data/accessToken").asText();
  }

  private HttpResponse<String> get(String path, String token) throws Exception {
    HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path)).GET();
    if (token != null) {
      builder.header("Authorization", "Bearer " + token);
    }
    return client().send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
  }

  private HttpResponse<String> post(String path, String token, String body) throws Exception {
    HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path))
      .header("Content-Type", "application/json");
    if (token != null) {
      builder.header("Authorization", "Bearer " + token);
    }
    builder.POST(body == null
      ? HttpRequest.BodyPublishers.noBody()
      : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
    return client().send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
  }

  private HttpClient client() {
    return HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
  }

  private URI uri(String path) {
    return URI.create("http://127.0.0.1:" + port + path);
  }
}

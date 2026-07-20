package com.intavern.quota;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.testconsole.TestScenarioCode;
import com.intavern.testconsole.TestScenarioRegistry;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.AfterEach;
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

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class QuotaAccountingIntegrationTest {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
  private static final ObjectMapper JSON = new ObjectMapper();

  @LocalServerPort
  private int port;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @Autowired
  private QuotaService quotaService;

  @Autowired
  private TestScenarioRegistry scenarios;

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("intavern.test-console.enabled", () -> "true");
    registry.add("intavern.fixtures.enabled", () -> "true");
  }

  @AfterEach
  void resetClock() {
    scenarios.deactivate(TestScenarioCode.CLOCK_FIXED, "global");
  }

  @Test
  void databaseEnforcesImmutableUsageAndConsistentPinnedPlanRevisions() {
    String usageTrigger = jdbcTemplate.queryForObject("""
      SELECT pg_get_triggerdef(trigger.oid)
      FROM pg_trigger trigger
      JOIN pg_class table_definition ON table_definition.oid = trigger.tgrelid
      WHERE table_definition.relname = 'QuotaUsage'
        AND trigger.tgname = 'QuotaUsage_immutable'
        AND NOT trigger.tgisinternal
      """, String.class);
    String assignmentConstraint = jdbcTemplate.queryForObject("""
      SELECT pg_get_constraintdef(constraint_definition.oid)
      FROM pg_constraint constraint_definition
      WHERE constraint_definition.conname = 'QuotaPlanAssignment_plan_revision_fkey'
      """, String.class);

    assertThat(usageTrigger).contains("BEFORE DELETE OR UPDATE");
    assertThat(assignmentConstraint)
      .contains("FOREIGN KEY (\"quotaPlanRevisionId\", \"quotaPlanId\")")
      .contains("REFERENCES \"QuotaPlanRevision\"(id, \"quotaPlanId\")");
  }

  @Test
  void settlesActualUsageAndReportsCurrentWindowWithoutLegacyQuotaCopies() throws Exception {
    TestContext context = contextAt("2026-08-01T10:00:00Z");
    activate(context.adminToken(), "fake-llm-success", "user-normal", null);
    String adventureId = createDraft(context.playerToken(), "Quota-Mira");

    JsonNode result = data(post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      context.playerToken(),
      "{\"commandId\":\"quota-success-1\",\"expectedVersion\":0}"
    ));
    assertThat(result.path("status").asText()).isEqualTo("SUCCEEDED");

    JsonNode quota = data(get("/api/v1/account/me/quota", context.playerToken()));
    JsonNode generations = meter(quota, "GENERATION_COUNT");
    JsonNode tokens = meter(quota, "TOKEN_COUNT");
    var accountingRows = jdbcTemplate.queryForList("""
      SELECT usage."occurredAt", usage."turnUnits", usage."promptTokens", usage."completionTokens",
        reservation."status" AS "reservationStatus"
      FROM "QuotaUsage" usage
      JOIN "QuotaReservation" reservation ON reservation."id" = usage."reservationId"
      WHERE usage."accountId" = 'user-normal'
      ORDER BY usage."occurredAt"
      """);
    assertThat(generations.path("limit").asLong()).isEqualTo(30);
    assertThat(generations.path("consumed").asLong())
      .as("meter=%s accountingRows=%s", generations, accountingRows)
      .isEqualTo(1);
    assertThat(generations.path("reserved").asLong()).isZero();
    assertThat(generations.path("remaining").asLong()).isEqualTo(29);
    assertThat(generations.path("resetAt").asText()).isEqualTo("2026-08-02T00:00:00Z");
    assertThat(tokens.path("consumed").asLong()).isEqualTo(30);
    assertThat(tokens.path("reserved").asLong()).isZero();
    assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM \"UserQuota\"", Integer.class)).isZero();
  }

  @Test
  void atomicallyRejectsASecondConcurrentAttemptAndCancellationReleasesCapacity() throws Exception {
    TestContext context = contextAt("2026-08-02T10:00:00Z");
    String firstAdventure = createDraft(context.playerToken(), "Concurrent-One");
    String secondAdventure = createDraft(context.playerToken(), "Concurrent-Two");
    activate(context.adminToken(), "generation-cancel-pending", "user-normal", null);

    CompletableFuture<HttpResponse<String>> first = CompletableFuture.supplyAsync(() -> {
      try {
        return post(
          "/api/v1/adventures/" + firstAdventure + "/opening-attempts",
          context.playerToken(),
          "{\"commandId\":\"quota-concurrent-1\",\"expectedVersion\":0}"
        );
      } catch (Exception exception) {
        throw new CompletionException(exception);
      }
    });
    awaitReserved(firstAdventure);

    HttpResponse<String> rejected = post(
      "/api/v1/adventures/" + secondAdventure + "/opening-attempts",
      context.playerToken(),
      "{\"commandId\":\"quota-concurrent-2\",\"expectedVersion\":0}"
    );
    assertThat(rejected.statusCode()).isEqualTo(429);
    assertThat(JSON.readTree(rejected.body()).path("code").asText()).isEqualTo("QUOTA_EXCEEDED");
    assertThat(JSON.readTree(rejected.body()).at("/data/metric").asText())
      .isEqualTo("CONCURRENT_ATTEMPTS");

    assertThat(post(
      "/api/v1/adventures/" + firstAdventure + "/attempts/by-command/quota-concurrent-1/cancellation",
      context.playerToken(),
      "{}"
    ).statusCode()).isEqualTo(200);
    assertThat(data(first.join()).path("status").asText()).isEqualTo("CANCELLED");

    activate(context.adminToken(), "fake-llm-success", "user-normal", null);
    assertThat(data(post(
      "/api/v1/adventures/" + secondAdventure + "/opening-attempts",
      context.playerToken(),
      "{\"commandId\":\"quota-concurrent-2\",\"expectedVersion\":0}"
    )).path("status").asText()).isEqualTo("SUCCEEDED");
  }

  @Test
  void advancingTheClockStartsANewWindowWithoutClearingUsageHistory() throws Exception {
    TestContext context = contextAt("2026-08-17T23:55:00Z");
    activate(context.adminToken(), "fake-llm-success", "user-normal", null);
    String adventureId = createDraft(context.playerToken(), "Rollover-Mira");
    post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      context.playerToken(),
      "{\"commandId\":\"quota-rollover-1\",\"expectedVersion\":0}"
    );
    assertThat(meter(data(get("/api/v1/account/me/quota", context.playerToken())), "GENERATION_COUNT")
      .path("consumed").asLong()).isEqualTo(1);
    Integer historicalUsageCount = jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"QuotaUsage\" WHERE \"accountId\" = 'user-normal'",
      Integer.class
    );
    assertThat(historicalUsageCount).isPositive();

    freezeClock(context.adminToken(), "2026-08-18T00:05:00Z");
    JsonNode nextWindow = meter(
      data(get("/api/v1/account/me/quota", context.playerToken())), "GENERATION_COUNT"
    );
    JsonNode sameWeek = meter(
      data(get("/api/v1/account/me/quota", context.playerToken())), "GENERATION_COUNT", "WEEK"
    );
    assertThat(nextWindow.path("consumed").asLong()).isZero();
    assertThat(nextWindow.path("remaining").asLong()).isEqualTo(30);
    assertThat(sameWeek.path("consumed").asLong()).isEqualTo(1);
    assertThat(sameWeek.path("resetAt").asText()).isEqualTo("2026-08-24T00:00:00Z");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"QuotaUsage\" WHERE \"accountId\" = 'user-normal'",
      Integer.class
    )).isEqualTo(historicalUsageCount);

    freezeClock(context.adminToken(), "2026-08-24T00:05:00Z");
    String nextWeekPlayerToken = login("user@example.com", "User123456!");
    JsonNode nextWeek = meter(
      data(get("/api/v1/account/me/quota", nextWeekPlayerToken)), "GENERATION_COUNT", "WEEK"
    );
    assertThat(nextWeek.path("consumed").asLong()).isZero();
    assertThat(nextWeek.path("remaining").asLong()).isEqualTo(210);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"QuotaUsage\" WHERE \"accountId\" = 'user-normal'",
      Integer.class
    )).isEqualTo(historicalUsageCount);
  }

  @Test
  void appendOnlyAdjustmentChangesAllowanceAndExhaustionIsEnforced() throws Exception {
    TestContext context = contextAt("2026-08-05T10:00:00Z");
    assertThat(post(
      "/api/v1/admin/accounts/user-normal/quota-adjustments",
      context.playerToken(),
      """
        {"metric":"GENERATION_COUNT","amount":-1,"reason":"must be forbidden",
         "effectiveFrom":"2026-08-05T00:00:00Z","effectiveTo":"2026-08-06T00:00:00Z"}
        """
    ).statusCode()).isEqualTo(403);
    HttpResponse<String> adjusted = post(
      "/api/v1/admin/accounts/user-normal/quota-adjustments",
      context.adminToken(),
      """
        {"metric":"GENERATION_COUNT","amount":-29,"reason":"Issue 08 exhaustion test",
         "effectiveFrom":"2026-08-05T00:00:00Z","effectiveTo":"2026-08-06T00:00:00Z"}
        """
    );
    assertThat(adjusted.statusCode()).isEqualTo(200);
    JsonNode before = meter(data(get("/api/v1/account/me/quota", context.playerToken())), "GENERATION_COUNT");
    assertThat(before.path("adjustment").asLong()).isEqualTo(-29);
    assertThat(before.path("remaining").asLong()).isEqualTo(1);

    activate(context.adminToken(), "fake-llm-success", "user-normal", null);
    String firstAdventure = createDraft(context.playerToken(), "Adjusted-One");
    post(
      "/api/v1/adventures/" + firstAdventure + "/opening-attempts",
      context.playerToken(),
      "{\"commandId\":\"quota-adjusted-1\",\"expectedVersion\":0}"
    );
    String secondAdventure = createDraft(context.playerToken(), "Adjusted-Two");
    HttpResponse<String> exhausted = post(
      "/api/v1/adventures/" + secondAdventure + "/opening-attempts",
      context.playerToken(),
      "{\"commandId\":\"quota-adjusted-2\",\"expectedVersion\":0}"
    );
    assertThat(exhausted.statusCode()).isEqualTo(429);
    assertThat(JSON.readTree(exhausted.body()).at("/data/metric").asText())
      .isEqualTo("GENERATION_COUNT");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"QuotaAdjustment\" WHERE \"accountId\" = 'user-normal'",
      Integer.class
    )).isEqualTo(1);
    assertThat(jdbcTemplate.queryForMap("""
      SELECT "operatorUserId", "action", "targetType", "requestId", "detailJson"::text AS "detailJson"
      FROM "AuditLog"
      WHERE "action" = 'QUOTA_ADJUSTMENT_APPENDED' AND "operatorUserId" = 'user-admin'
      """))
      .containsEntry("operatorUserId", "user-admin")
      .containsEntry("action", "QUOTA_ADJUSTMENT_APPENDED")
      .containsEntry("targetType", "QUOTA_ADJUSTMENT")
      .satisfies(row -> {
        assertThat(row.get("requestId")).isNotNull();
        assertThat((String) row.get("detailJson"))
          .contains("user-normal", "GENERATION_COUNT", "Issue 08 exhaustion test");
      });
  }

  @Test
  void expiredReservationWithoutAValidLeaseTerminatesAndReleasesExactlyOnce() throws Exception {
    TestContext context = contextAt("2026-08-06T10:00:00Z");
    activate(context.adminToken(), "fake-llm-success", "user-normal", null);
    activate(context.adminToken(), "generation-crash-before-call", "user-normal", null);
    String adventureId = createDraft(context.playerToken(), "Expired-Mira");
    JsonNode started = data(post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      context.playerToken(),
      "{\"commandId\":\"quota-expired-1\",\"expectedVersion\":0}"
    ));
    assertThat(started.path("status").asText()).isEqualTo("STARTED");

    Instant expiredAt = Instant.parse("2026-08-06T10:11:00Z");
    assertThat(quotaService.reconcileExpiredReservation(expiredAt)).isTrue();
    assertThat(quotaService.reconcileExpiredReservation(expiredAt)).isFalse();
    JsonNode terminal = data(get(
      "/api/v1/adventures/" + adventureId + "/attempts/by-command/quota-expired-1",
      context.playerToken()
    ));
    assertThat(terminal.path("status").asText()).isEqualTo("FAILED");
    assertThat(terminal.path("failureCode").asText()).isEqualTo("RESERVATION_EXPIRED");
    assertThat(jdbcTemplate.queryForMap("""
      SELECT reservation."status" AS "reservationStatus", job."status" AS "jobStatus"
      FROM "QuotaReservation" reservation
      JOIN "GenerationJob" job ON job."attemptId" = reservation."attemptId"
      WHERE reservation."attemptId" = ?
      """, started.path("attemptId").asText()))
      .containsEntry("reservationStatus", "RELEASED")
      .containsEntry("jobStatus", "COMPLETED");
  }

  private TestContext contextAt(String instant) throws Exception {
    scenarios.activate(
      TestScenarioCode.CLOCK_FIXED,
      "global",
      60,
      java.util.Map.of("instant", instant)
    );
    String adminToken = login("admin@example.com", "Admin123456!");
    publishInitialConfiguration(adminToken);
    return new TestContext(adminToken, login("user@example.com", "User123456!"));
  }

  private void freezeClock(String adminToken, String instant) throws Exception {
    assertThat(post(
      "/api/v1/admin/test-console/scenarios/clock-fixed",
      adminToken,
      "{\"scope\":\"global\",\"ttlSeconds\":60,\"parameters\":{\"instant\":\"" + instant + "\"}}"
    ).statusCode()).isEqualTo(200);
  }

  private void activate(String adminToken, String code, String scope, String parameters) throws Exception {
    String suffix = parameters == null ? "" : ",\"parameters\":" + parameters;
    assertThat(post(
      "/api/v1/admin/test-console/scenarios/" + code,
      adminToken,
      "{\"scope\":\"" + scope + "\",\"ttlSeconds\":60" + suffix + "}"
    ).statusCode()).isEqualTo(200);
  }

  private void publishInitialConfiguration(String adminToken) throws Exception {
    publishRevision(adminToken, "WORLD_REVISION", "world-emberfall-r1");
    publishRevision(adminToken, "MODEL_PROFILE_REVISION", "model-profile-standard-local-r1");
    publishRevision(adminToken, "GENERATION_POLICY_RELEASE", "generation-policy-baseline-r1");
    publishRevision(adminToken, "QUOTA_PLAN_REVISION", "quota-free-r1");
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
    assertThat(revision).isNotNull();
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
        adminToken, null
      ).statusCode()).isEqualTo(200);
    }
    if (!"ACTIVE".equals(revision.path("lifecycle").asText())) {
      assertThat(post(
        "/api/v1/admin/reference-data/revisions/" + pathKind + "/" + id + "/activate",
        adminToken, null
      ).statusCode()).isEqualTo(200);
    }
  }

  private void publishGenerationRevision(String token, String kind, String id, String lifecycle) throws Exception {
    String resource = "MODEL_PROFILE_REVISION".equals(kind)
      ? "model-profile-revisions" : "generation-policy-releases";
    if ("DRAFT".equals(lifecycle)) {
      assertThat(post("/api/v1/admin/generation-governance/" + resource + "/" + id + "/validate", token,
        "{\"reason\":\"prepare quota accounting fixture\"}").statusCode()).isEqualTo(200);
      lifecycle = "VALIDATED";
    }
    if ("VALIDATED".equals(lifecycle) || "RETIRED".equals(lifecycle)) {
      String action = "RETIRED".equals(lifecycle) ? "reactivate" : "activate";
      assertThat(post("/api/v1/admin/generation-governance/" + resource + "/" + id + "/" + action, token,
        "{\"reason\":\"publish quota accounting fixture\"}").statusCode()).isEqualTo(200);
    }
  }

  private void publishQuotaRevision(String adminToken, String id, String lifecycle) throws Exception {
    if ("DRAFT".equals(lifecycle)) {
      assertThat(post("/api/v1/admin/quota-governance/revisions/" + id + "/validate", adminToken,
        "{\"reason\":\"prepare quota accounting fixture\"}").statusCode()).isEqualTo(200);
      lifecycle = "VALIDATED";
    }
    if ("VALIDATED".equals(lifecycle) || "RETIRED".equals(lifecycle)) {
      String action = "RETIRED".equals(lifecycle) ? "reactivate" : "activate";
      assertThat(post("/api/v1/admin/quota-governance/revisions/" + id + "/" + action, adminToken,
        "{\"reason\":\"publish quota accounting fixture\"}").statusCode()).isEqualTo(200);
    }
  }

  private String createDraft(String playerToken, String name) throws Exception {
    return data(post(
      "/api/v1/adventures",
      playerToken,
      """
        {"worldRevisionId":"world-emberfall-r1","modelProfileCode":"STANDARD_LOCAL",
         "character":{"name":"%s","className":"Wayfarer","bio":"Quota test",
         "attributes":{"insight":3,"resolve":4,"vitality":3},"talentIds":[]}}
        """.formatted(name)
    )).path("adventureId").asText();
  }

  private JsonNode meter(JsonNode quota, String metric) {
    for (JsonNode meter : quota.path("meters")) {
      if (metric.equals(meter.path("metric").asText())) {
        return meter;
      }
    }
    throw new AssertionError("Missing quota meter " + metric);
  }

  private JsonNode meter(JsonNode quota, String metric, String windowUnit) {
    for (JsonNode meter : quota.path("meters")) {
      if (metric.equals(meter.path("metric").asText())
        && windowUnit.equals(meter.path("windowUnit").asText())) {
        return meter;
      }
    }
    throw new AssertionError("Missing quota meter " + metric + "/" + windowUnit);
  }

  private void awaitReserved(String adventureId) throws InterruptedException {
    long deadline = System.nanoTime() + Duration.ofSeconds(3).toNanos();
    while (System.nanoTime() < deadline) {
      Integer count = jdbcTemplate.queryForObject("""
        SELECT COUNT(*) FROM "QuotaReservation"
        WHERE "adventureId" = ? AND "status" = 'RESERVED'
        """, Integer.class, adventureId);
      if (count != null && count > 0) {
        return;
      }
      Thread.sleep(20);
    }
    throw new AssertionError("Timed out waiting for Quota Reservation");
  }

  private String login(String email, String password) throws Exception {
    HttpResponse<String> response = post(
      "/api/v1/auth/login", null,
      "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"
    );
    assertThat(response.statusCode()).isEqualTo(200);
    return data(response).path("accessToken").asText();
  }

  private JsonNode data(HttpResponse<String> response) throws Exception {
    assertThat(response.statusCode()).isEqualTo(200);
    return JSON.readTree(response.body()).path("data");
  }

  private HttpResponse<String> get(String path, String token) throws Exception {
    HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path)).GET();
    if (token != null) {
      builder.header("Authorization", "Bearer " + token);
    }
    return client().send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
  }

  private HttpResponse<String> post(String path, String token, String body) throws Exception {
    HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json");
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

  private record TestContext(String adminToken, String playerToken) {
  }
}

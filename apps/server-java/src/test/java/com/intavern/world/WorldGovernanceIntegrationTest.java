package com.intavern.world;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class WorldGovernanceIntegrationTest {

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
  void concurrentPublicationSubmissionsCreateExactlyOnePendingReview() throws Exception {
    TestContext context = context();
    String revisionId = createPrivateRevision(context.creatorToken(), "concurrent-review");
    CountDownLatch start = new CountDownLatch(1);

    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      Future<Integer> first = executor.submit(() -> submitAfter(start, context.creatorToken(), revisionId, "case-a"));
      Future<Integer> second = executor.submit(() -> submitAfter(start, context.creatorToken(), revisionId, "case-b"));
      start.countDown();

      assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(200, 409);
    }
    assertThat(jdbcTemplate.queryForObject("""
      SELECT COUNT(*) FROM "WorldPublicationReview"
      WHERE "worldRevisionId" = ? AND "status" = 'SUBMITTED'
      """, Integer.class, revisionId)).isEqualTo(1);
  }

  @Test
  void approvalPublishesTheRevisionAndBlockAlwaysTakesPrecedenceUntilCleared() throws Exception {
    TestContext context = context();
    String revisionId = createPrivateRevision(context.creatorToken(), "catalog-visibility");

    assertThat(hasOption(context.creatorToken(), revisionId)).isTrue();
    assertThat(hasOption(context.playerToken(), revisionId)).isFalse();

    String reviewId = submit(context.creatorToken(), revisionId);
    assertThat(post(
      "/api/v1/admin/world-governance/reviews/" + reviewId + "/approved",
      context.adminToken(),
      "{\"expectedVersion\":0,\"reason\":\"meets publication policy\",\"evidence\":[\"case-approved\"]}"
    ).statusCode()).isEqualTo(200);
    assertThat(hasOption(context.playerToken(), revisionId)).isTrue();

    assertThat(safety(context.adminToken(), revisionId, "block", 0).statusCode()).isEqualTo(200);
    assertThat(hasOption(context.creatorToken(), revisionId)).isFalse();
    assertThat(hasOption(context.playerToken(), revisionId)).isFalse();
    assertThat(createDraft(context.creatorToken(), revisionId, "Blocked-Mira").statusCode()).isEqualTo(503);

    assertThat(safety(context.adminToken(), revisionId, "clear", 1).statusCode()).isEqualTo(200);
    assertThat(hasOption(context.creatorToken(), revisionId)).isTrue();
    assertThat(hasOption(context.playerToken(), revisionId)).isTrue();
  }

  @Test
  void blockingDuringProviderWorkFailsTheAttemptWithoutMutatingPinnedHistory() throws Exception {
    TestContext context = context();
    String revisionId = createPrivateRevision(context.creatorToken(), "block-race");
    String adventureId = data(createDraft(context.creatorToken(), revisionId, "Race-Mira"))
      .path("adventureId").asText();
    activate(context.adminToken(), "generation-cancel-commit-race", "user-tester", "{\"delayMs\":350}");

    try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
      Future<HttpResponse<String>> opening = executor.submit(() -> post(
        "/api/v1/adventures/" + adventureId + "/opening-attempts",
        context.creatorToken(),
        "{\"commandId\":\"world-block-race\",\"expectedVersion\":0}"
      ));
      awaitProviderWork(adventureId);

      assertThat(safety(context.adminToken(), revisionId, "block", 0).statusCode()).isEqualTo(200);
      JsonNode attempt = data(opening.get());
      assertThat(attempt.path("status").asText()).isEqualTo("FAILED");
      assertThat(attempt.path("failureCode").asText()).isEqualTo("WORLD_SAFETY_BLOCKED");
    }

    assertThat(jdbcTemplate.queryForMap("""
      SELECT adventure."status"::text AS "adventureStatus", adventure."version",
        attempt."status" AS "attemptStatus", attempt."failureCode",
        reservation."status" AS "reservationStatus", job."status" AS "jobStatus"
      FROM "GameSession" adventure
      JOIN "GenerationAttempt" attempt ON attempt."adventureId" = adventure."id"
      JOIN "QuotaReservation" reservation ON reservation."attemptId" = attempt."id"
      JOIN "GenerationJob" job ON job."attemptId" = attempt."id"
      WHERE adventure."id" = ?
      """, adventureId))
      .containsEntry("adventureStatus", "DRAFT")
      .containsEntry("version", 0)
      .containsEntry("attemptStatus", "FAILED")
      .containsEntry("failureCode", "WORLD_SAFETY_BLOCKED")
      .containsEntry("reservationStatus", "RELEASED")
      .containsEntry("jobStatus", "COMPLETED");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"GameTurn\" WHERE \"sessionId\" = ?", Integer.class, adventureId
    )).isZero();
  }

  @Test
  void safetyPermissionIsIndependentAndDangerousCommandsRequireRecentStepUp() throws Exception {
    TestContext context = context();
    String revisionId = createPrivateRevision(context.creatorToken(), "permission-boundary");
    String reviewId = submit(context.creatorToken(), revisionId);

    assertThat(get("/api/v1/admin/world-governance/revisions", context.playerToken()).statusCode())
      .isEqualTo(403);
    grantSafetyOnlyRoleToCreator();
    LoginSession safetyOperator = loginSession("tester@example.com", "Tester123456!");
    assertThat(get("/api/v1/admin/world-governance/revisions", safetyOperator.accessToken()).statusCode())
      .isEqualTo(200);
    assertThat(post(
      "/api/v1/admin/world-governance/reviews/" + reviewId + "/approved",
      safetyOperator.accessToken(),
      "{\"expectedVersion\":0,\"reason\":\"must not be authorized\",\"evidence\":[]}"
    ).statusCode()).isEqualTo(403);
    assertThat(safety(safetyOperator.accessToken(), revisionId, "block", 0).statusCode()).isEqualTo(200);

    LoginSession admin = loginSession("admin@example.com", "Admin123456!");
    jdbcTemplate.update(
      "UPDATE \"AuthSession\" SET \"stepUpAuthenticatedAt\" = CURRENT_TIMESTAMP - INTERVAL '11 minutes' WHERE \"id\" = ?",
      admin.sessionId()
    );
    HttpResponse<String> rejected = safety(admin.accessToken(), revisionId, "clear", 1);
    assertThat(rejected.statusCode()).isEqualTo(403);
    assertThat(JSON.readTree(rejected.body()).path("code").asText()).isEqualTo("STEP_UP_REQUIRED");
    assertThat(jdbcTemplate.queryForObject("""
      SELECT COUNT(*) FROM "WorldSafetyBlockEvent" WHERE "worldRevisionId" = ?
      """, Integer.class, revisionId)).isEqualTo(1);
  }

  @Test
  void privateListProjectsLatestReviewStateAndOptionsCarryOriginFlags() throws Exception {
    TestContext context = context();
    String revisionId = createPrivateRevision(context.creatorToken(), "review-projection");

    JsonNode fresh = ownedRevision(context.creatorToken(), revisionId);
    assertThat(fresh.path("visibility").asText()).isEqualTo("PRIVATE");
    assertThat(fresh.path("reviewStatus").isNull()).isTrue();
    assertThat(fresh.path("reviewId").isNull()).isTrue();

    String firstReviewId = submit(context.creatorToken(), revisionId);
    JsonNode submitted = ownedRevision(context.creatorToken(), revisionId);
    assertThat(submitted.path("reviewId").asText()).isEqualTo(firstReviewId);
    assertThat(submitted.path("reviewStatus").asText()).isEqualTo("SUBMITTED");
    assertThat(submitted.path("reviewAttemptNo").asInt()).isEqualTo(1);
    assertThat(submitted.path("reviewVersion").asInt()).isZero();

    assertThat(post(
      "/api/v1/worlds/private/publication-reviews/" + firstReviewId + "/withdraw",
      context.creatorToken(),
      "{\"expectedVersion\":0}"
    ).statusCode()).isEqualTo(200);
    assertThat(ownedRevision(context.creatorToken(), revisionId).path("reviewStatus").asText())
      .isEqualTo("WITHDRAWN");

    String secondReviewId = submit(context.creatorToken(), revisionId);
    assertThat(post(
      "/api/v1/admin/world-governance/reviews/" + secondReviewId + "/approved",
      context.adminToken(),
      "{\"expectedVersion\":0,\"reason\":\"meets publication policy\",\"evidence\":[]}"
    ).statusCode()).isEqualTo(200);
    JsonNode approved = ownedRevision(context.creatorToken(), revisionId);
    assertThat(approved.path("reviewStatus").asText()).isEqualTo("APPROVED");
    assertThat(approved.path("reviewAttemptNo").asInt()).isEqualTo(2);
    assertThat(approved.path("visibility").asText()).isEqualTo("PUBLIC");

    // Origin flags: the creator owns the community world, other players do not,
    // and the official preset carries the official flag for everyone.
    JsonNode creatorOption = option(context.creatorToken(), revisionId);
    assertThat(creatorOption.path("official").asBoolean()).isFalse();
    assertThat(creatorOption.path("owned").asBoolean()).isTrue();
    JsonNode playerOption = option(context.playerToken(), revisionId);
    assertThat(playerOption.path("official").asBoolean()).isFalse();
    assertThat(playerOption.path("owned").asBoolean()).isFalse();
    JsonNode officialOption = optionByCode(context.playerToken(), "EMBERFALL");
    assertThat(officialOption.path("official").asBoolean()).isTrue();
    assertThat(officialOption.path("owned").asBoolean()).isFalse();
  }

  private JsonNode ownedRevision(String token, String revisionId) throws Exception {
    JsonNode revisions = data(get("/api/v1/worlds/private", token));
    for (JsonNode revision : revisions) {
      if (revisionId.equals(revision.path("worldRevisionId").asText())) return revision;
    }
    throw new AssertionError("Owned revision " + revisionId + " is missing from the private list");
  }

  private JsonNode option(String token, String revisionId) throws Exception {
    JsonNode options = data(get("/api/v1/adventures/options", token));
    for (JsonNode candidate : options) {
      if (revisionId.equals(candidate.path("worldRevisionId").asText())) return candidate;
    }
    throw new AssertionError("Adventure option for revision " + revisionId + " is missing");
  }

  private JsonNode optionByCode(String token, String worldCode) throws Exception {
    JsonNode options = data(get("/api/v1/adventures/options", token));
    for (JsonNode candidate : options) {
      if (worldCode.equals(candidate.path("worldCode").asText())) return candidate;
    }
    throw new AssertionError("Adventure option for world " + worldCode + " is missing");
  }

  private TestContext context() throws Exception {
    String adminToken = loginSession("admin@example.com", "Admin123456!").accessToken();
    publishRevision(adminToken, "WORLD_REVISION", "world-emberfall-r1");
    publishRevision(adminToken, "MODEL_PROFILE_REVISION", "model-profile-standard-local-r1");
    publishRevision(adminToken, "GENERATION_POLICY_RELEASE", "generation-policy-baseline-r1");
    publishRevision(adminToken, "QUOTA_PLAN_REVISION", "quota-free-r1");
    publishRevision(adminToken, "QUOTA_PLAN_REVISION", "quota-tester-full-r1");
    return new TestContext(
      adminToken,
      loginSession("tester@example.com", "Tester123456!").accessToken(),
      loginSession("user@example.com", "User123456!").accessToken()
    );
  }

  private String createPrivateRevision(String token, String suffix) throws Exception {
    ObjectNode manifest;
    try (var input = new ClassPathResource("reference/worlds/emberfall-v1.json").getInputStream()) {
      manifest = (ObjectNode) JSON.readTree(input);
    }
    manifest.put("worldName", "Governance " + suffix);
    ObjectNode body = JSON.createObjectNode();
    body.put("commandId", suffix + "-" + UUID.randomUUID());
    body.set("manifest", manifest);
    HttpResponse<String> response = post("/api/v1/worlds/private", token, body.toString());
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return data(response).path("worldRevisionId").asText();
  }

  private String submit(String token, String revisionId) throws Exception {
    HttpResponse<String> response = post(
      "/api/v1/worlds/private/revisions/" + revisionId + "/publication-reviews",
      token,
      "{\"evidence\":[\"creator-submission\"]}"
    );
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return data(response).path("reviewId").asText();
  }

  private int submitAfter(CountDownLatch start, String token, String revisionId, String evidence) throws Exception {
    start.await();
    return post(
      "/api/v1/worlds/private/revisions/" + revisionId + "/publication-reviews",
      token,
      "{\"evidence\":[\"" + evidence + "\"]}"
    ).statusCode();
  }

  private boolean hasOption(String token, String revisionId) throws Exception {
    JsonNode options = data(get("/api/v1/adventures/options", token));
    for (JsonNode option : options) {
      if (revisionId.equals(option.path("worldRevisionId").asText())) return true;
    }
    return false;
  }

  private HttpResponse<String> createDraft(String token, String revisionId, String name) throws Exception {
    return post(
      "/api/v1/adventures",
      token,
      """
        {"worldRevisionId":"%s","modelProfileCode":"STANDARD_LOCAL",
         "character":{"name":"%s","className":"Wayfarer","bio":"Governance integration test",
         "attributes":{"insight":3,"resolve":3,"vitality":3},"talentIds":[]}}
        """.formatted(revisionId, name)
    );
  }

  private HttpResponse<String> safety(
    String token,
    String revisionId,
    String action,
    int expectedEventNo
  ) throws Exception {
    return post(
      "/api/v1/admin/world-governance/revisions/" + revisionId + "/safety/" + action,
      token,
      "{\"expectedEventNo\":" + expectedEventNo
        + ",\"reasonCode\":\"POLICY_VIOLATION\",\"reason\":\"verified safety case\","
        + "\"evidence\":[\"case-safety\"]}"
    );
  }

  private void activate(String adminToken, String code, String scope, String parameters) throws Exception {
    assertThat(post(
      "/api/v1/admin/test-console/scenarios/" + code,
      adminToken,
      "{\"scope\":\"" + scope + "\",\"ttlSeconds\":60,\"parameters\":" + parameters + "}"
    ).statusCode()).isEqualTo(200);
  }

  private void awaitProviderWork(String adventureId) throws InterruptedException {
    long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
    while (System.nanoTime() < deadline) {
      Integer count = jdbcTemplate.queryForObject("""
        SELECT COUNT(*) FROM "GenerationProviderRequest" request
        JOIN "GenerationAttempt" attempt ON attempt."id" = request."attemptId"
        WHERE attempt."adventureId" = ? AND request."status" = 'STARTED'
        """, Integer.class, adventureId);
      if (count != null && count > 0) return;
      Thread.sleep(20);
    }
    throw new AssertionError("Timed out waiting for provider work");
  }

  private void grantSafetyOnlyRoleToCreator() {
    jdbcTemplate.update("""
      INSERT INTO "RoleDefinition" ("id", "code", "name", "description", "isSystem", "createdAt", "updatedAt")
      VALUES ('role-safety-integration', 'SAFETY_INTEGRATION', 'Safety integration', 'Test-only role', false,
        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
      ON CONFLICT ("id") DO NOTHING
      """);
    jdbcTemplate.update("""
      INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
      SELECT 'rp-safety-integration', 'role-safety-integration', permission."id", CURRENT_TIMESTAMP
      FROM "Permission" permission WHERE permission."code" = 'world.safety.block'
      ON CONFLICT ("roleId", "permissionId") DO NOTHING
      """);
    jdbcTemplate.update("""
      INSERT INTO "UserRoleAssignment" ("id", "userId", "roleId", "assignmentSource", "assignedAt")
      VALUES ('ura-safety-integration', 'user-tester', 'role-safety-integration', 'ADMIN', CURRENT_TIMESTAMP)
      ON CONFLICT ("userId", "roleId") DO NOTHING
      """);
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
        "/api/v1/admin/reference-data/revisions/" + pathKind + "/" + id + "/validate",
        adminToken,
        null
      ).statusCode()).isEqualTo(200);
      lifecycle = "VALIDATED";
    }
    if (!"ACTIVE".equals(lifecycle)) {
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
        "{\"reason\":\"prepare world governance fixture\"}").statusCode()).isEqualTo(200);
      lifecycle = "VALIDATED";
    }
    if ("VALIDATED".equals(lifecycle) || "RETIRED".equals(lifecycle)) {
      String action = "RETIRED".equals(lifecycle) ? "reactivate" : "activate";
      assertThat(post("/api/v1/admin/generation-governance/" + resource + "/" + id + "/" + action, token,
        "{\"reason\":\"publish world governance fixture\"}").statusCode()).isEqualTo(200);
    }
  }

  private void publishQuotaRevision(String adminToken, String id, String lifecycle) throws Exception {
    if ("DRAFT".equals(lifecycle)) {
      assertThat(post("/api/v1/admin/quota-governance/revisions/" + id + "/validate", adminToken,
        "{\"reason\":\"prepare world governance fixture\"}").statusCode()).isEqualTo(200);
      lifecycle = "VALIDATED";
    }
    if ("VALIDATED".equals(lifecycle) || "RETIRED".equals(lifecycle)) {
      String action = "RETIRED".equals(lifecycle) ? "reactivate" : "activate";
      assertThat(post("/api/v1/admin/quota-governance/revisions/" + id + "/" + action, adminToken,
        "{\"reason\":\"publish world governance fixture\"}").statusCode()).isEqualTo(200);
    }
  }

  private LoginSession loginSession(String email, String password) throws Exception {
    HttpResponse<String> response = post(
      "/api/v1/auth/login",
      null,
      "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"
    );
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    JsonNode body = data(response);
    return new LoginSession(body.path("accessToken").asText(), body.at("/session/sessionId").asText());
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

  private record TestContext(String adminToken, String creatorToken, String playerToken) {
  }

  private record LoginSession(String accessToken, String sessionId) {
  }
}

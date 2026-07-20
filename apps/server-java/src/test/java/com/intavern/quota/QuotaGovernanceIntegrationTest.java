package com.intavern.quota;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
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
 * Quota governance acceptance through real HTTP and PostgreSQL. Publishing a
 * new revision never rewrites existing assignments; migrations are explicit,
 * time-bounded, permission-gated, and audited.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class QuotaGovernanceIntegrationTest {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  private static final ObjectMapper JSON = new ObjectMapper();

  @LocalServerPort
  private int port;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @Autowired
  private QuotaService quotaService;

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("intavern.test-console.enabled", () -> "true");
    registry.add("intavern.fixtures.enabled", () -> "true");
  }

  @Test
  void publishesANewPlanRevisionWithoutRewritingExistingAssignments() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    String testerId = accountId("user@example.com");
    String assignedBefore = jdbcTemplate.queryForObject(
      currentAssignmentSql(),
      String.class,
      testerId
    );
    assertThat(jdbcTemplate.queryForObject(
      """
      SELECT plan."code"
      FROM "QuotaPlanRevision" revision
      JOIN "QuotaPlan" plan ON plan."id" = revision."quotaPlanId"
      WHERE revision."id" = ?
      """,
      String.class,
      assignedBefore
    )).isEqualTo("FREE");
    publishIfDraft(adminToken, assignedBefore);

    JsonNode draft = data(post(
      "/api/v1/admin/quota-governance/plans/FREE/revisions",
      adminToken,
      revisionBody("免费方案", 30, 120000, 2, 6, false, 30, 120000, 2, "prepare FREE r2")
    ));
    String revisionId = draft.path("revisionId").asText();
    assertThat(draft.path("lifecycle").asText()).isEqualTo("DRAFT");
    assertThat(revisionId).isNotBlank().isNotEqualTo(assignedBefore);

    JsonNode validated = data(post(
      "/api/v1/admin/quota-governance/revisions/" + revisionId + "/validate",
      adminToken,
      "{\"reason\":\"quota review approved\"}"
    ));
    assertThat(validated.path("lifecycle").asText()).isEqualTo("VALIDATED");

    JsonNode activated = data(post(
      "/api/v1/admin/quota-governance/revisions/" + revisionId + "/activate",
      adminToken,
      "{\"reason\":\"publish new FREE revision\"}"
    ));
    assertThat(activated.path("lifecycle").asText()).isEqualTo("ACTIVE");
    assertThat(jdbcTemplate.queryForObject(
      currentAssignmentSql(),
      String.class,
      testerId
    )).isEqualTo(assignedBefore);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"lifecycle\"::text FROM \"QuotaPlanRevision\" WHERE \"id\" = ?",
      String.class,
      assignedBefore
    )).isEqualTo("RETIRED");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AuditLog\" WHERE \"targetId\" = ? AND \"detailJson\"->>'reason' = 'publish new FREE revision'",
      Integer.class,
      revisionId
    )).isEqualTo(1);
  }

  @Test
  void schedulesAnExplicitMigrationAndKeepsTheCurrentPlanUntilItsEffectiveTime() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    String testerId = accountId("tester@example.com");
    String currentRevisionId = jdbcTemplate.queryForObject(
      currentAssignmentSql(),
      String.class,
      testerId
    );
    publishIfDraft(adminToken, currentRevisionId);
    JsonNode draft = data(post(
      "/api/v1/admin/quota-governance/plans/GOVERNED/revisions",
      adminToken,
      revisionBody("治理测试方案", 60, 240000, 3, 8, true, 60, 240000, 3, "create governed plan")
    ));
    String revisionId = draft.path("revisionId").asText();
    post(
      "/api/v1/admin/quota-governance/revisions/" + revisionId + "/validate",
      adminToken,
      "{\"reason\":\"validated governed plan\"}"
    );
    post(
      "/api/v1/admin/quota-governance/revisions/" + revisionId + "/activate",
      adminToken,
      "{\"reason\":\"activate governed plan\"}"
    );

    Instant migrationAt = Instant.parse("2030-01-02T00:00:00Z");
    JsonNode migration = data(post(
      "/api/v1/admin/quota-governance/accounts/" + testerId + "/migrations",
      adminToken,
      "{\"quotaPlanRevisionId\":\"" + revisionId + "\",\"effectiveFrom\":\"" + migrationAt
        + "\",\"reason\":\"scheduled commercial migration\"}"
    ));
    assertThat(migration.path("effectiveFrom").asText()).startsWith("2030-01-02T00:00:00");

    QuotaService.QuotaSummary before = quotaService.summary(testerId, migrationAt.minusSeconds(1));
    QuotaService.QuotaSummary after = quotaService.summary(testerId, migrationAt.plusSeconds(1));
    assertThat(before.quotaPlanRevisionId()).isNotEqualTo(revisionId);
    assertThat(after.quotaPlanRevisionId()).isEqualTo(revisionId);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"QuotaPlanAssignment\" WHERE \"userId\" = ?",
      Integer.class,
      testerId
    )).isGreaterThanOrEqualTo(2);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AuditLog\" WHERE \"action\" = 'QUOTA_ASSIGNMENT_MIGRATION_SCHEDULED' AND \"targetId\" = ?",
      Integer.class,
      testerId
    )).isEqualTo(1);
  }

  @Test
  void rejectsUnauthorizedCommandsAndInvalidDraftValidation() throws Exception {
    String playerToken = login("user@example.com", "User123456!");
    assertThat(post(
      "/api/v1/admin/quota-governance/plans/NO_ACCESS/revisions",
      null,
      revisionBody("匿名方案", 1, 1, 1, 1, false, 1, 1, 1, "anonymous")
    ).statusCode()).isEqualTo(401);
    assertThat(post(
      "/api/v1/admin/quota-governance/plans/NO_ACCESS/revisions",
      playerToken,
      revisionBody("越权方案", 1, 1, 1, 1, false, 1, 1, 1, "forbidden")
    ).statusCode()).isEqualTo(403);

    String adminToken = login("admin@example.com", "Admin123456!");
    JsonNode invalidDraft = data(post(
      "/api/v1/admin/quota-governance/plans/INVALID_GOV/revisions",
      adminToken,
      """
      {
        "planName":"无效治理方案",
        "dailyTurnLimit":10,
        "dailyTokenLimit":1000,
        "maxCharacterCount":1,
        "maxActiveAdventureCount":1,
        "canUploadCustomWorld":false,
        "eligibleModelProfileCodes":["STANDARD_LOCAL"],
        "limits":[
          {"metric":"GENERATION_COUNT","windowUnit":"DAY","windowSize":1,"limitAmount":10},
          {"metric":"TOKEN_COUNT","windowUnit":"DAY","windowSize":1,"limitAmount":1000}
        ],
        "reason":"create invalid draft"
      }
      """
    ));
    String revisionId = invalidDraft.path("revisionId").asText();
    HttpResponse<String> rejected = post(
      "/api/v1/admin/quota-governance/revisions/" + revisionId + "/validate",
      adminToken,
      "{\"reason\":\"should fail validation\"}"
    );
    assertThat(rejected.statusCode()).as(rejected.body()).isEqualTo(400);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"lifecycle\"::text FROM \"QuotaPlanRevision\" WHERE \"id\" = ?",
      String.class,
      revisionId
    )).isEqualTo("DRAFT");

    String bypassRevisionId = data(post(
      "/api/v1/admin/quota-governance/plans/BYPASS_GOV/revisions",
      adminToken,
      revisionBody("旧入口隔离方案", 10, 1000, 1, 1, false, 10, 1000, 1, "prepare bypass probe")
    )).path("revisionId").asText();
    assertThat(post(
      "/api/v1/admin/reference-data/revisions/quota-plan-revision/" + bypassRevisionId + "/validate",
      adminToken,
      ""
    ).statusCode()).isEqualTo(400);
    assertThat(post(
      "/api/v1/admin/reference-data/revisions/quota-plan-revision/" + bypassRevisionId + "/activate",
      adminToken,
      ""
    ).statusCode()).isEqualTo(400);
    assertThat(post(
      "/api/v1/admin/reference-data/revisions/quota-plan-revision/" + bypassRevisionId + "/retire",
      adminToken,
      ""
    ).statusCode()).isEqualTo(400);

    String inconsistentRevisionId = data(post(
      "/api/v1/admin/quota-governance/plans/INCONSISTENT_GOV/revisions",
      adminToken,
      revisionBody("不一致额度方案", 30, 30000, 1, 1, false, 1, 30000, 1, "create mismatch probe")
    )).path("revisionId").asText();
    assertThat(post(
      "/api/v1/admin/quota-governance/revisions/" + inconsistentRevisionId + "/validate",
      adminToken,
      "{\"reason\":\"mismatched daily limit must fail\"}"
    ).statusCode()).isEqualTo(400);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"lifecycle\"::text FROM \"QuotaPlanRevision\" WHERE \"id\" = ?",
      String.class,
      inconsistentRevisionId
    )).isEqualTo("DRAFT");
  }

  @Test
  void activationCannotRetireAnActiveSiblingWithoutTheRetirePermission() throws Exception {
    jdbcTemplate.update(
      "DELETE FROM \"RolePermission\" WHERE \"roleId\" = 'role-admin' AND \"permissionId\" = 'perm-quota-plan-retire'"
    );
    try {
      String limitedAdminToken = login("admin@example.com", "Admin123456!");
      String firstRevisionId = createValidDraft(limitedAdminToken, "COMPOUND_PERMISSION_GOV", "复合权限方案");
      postOk("/api/v1/admin/quota-governance/revisions/" + firstRevisionId + "/validate", limitedAdminToken,
        "{\"reason\":\"validate first compound permission plan\"}");
      postOk("/api/v1/admin/quota-governance/revisions/" + firstRevisionId + "/activate", limitedAdminToken,
        "{\"reason\":\"first activation has no sibling to retire\"}");
      String secondRevisionId = data(post(
        "/api/v1/admin/quota-governance/plans/COMPOUND_PERMISSION_GOV/revisions",
        limitedAdminToken,
        revisionBody("复合权限方案", 22, 44000, 2, 4, false, 22, 44000, 2, "create compound permission r2")
      )).path("revisionId").asText();
      postOk("/api/v1/admin/quota-governance/revisions/" + secondRevisionId + "/validate", limitedAdminToken,
        "{\"reason\":\"validate second compound permission plan\"}");

      HttpResponse<String> rejected = post(
        "/api/v1/admin/quota-governance/revisions/" + secondRevisionId + "/activate",
        limitedAdminToken,
        "{\"reason\":\"replacement requires retire permission\"}"
      );
      assertThat(rejected.statusCode()).as(rejected.body()).isEqualTo(403);
      assertThat(jdbcTemplate.queryForObject(
        "SELECT \"lifecycle\"::text FROM \"QuotaPlanRevision\" WHERE \"id\" = ?",
        String.class,
        firstRevisionId
      )).isEqualTo("ACTIVE");
      assertThat(jdbcTemplate.queryForObject(
        "SELECT \"lifecycle\"::text FROM \"QuotaPlanRevision\" WHERE \"id\" = ?",
        String.class,
        secondRevisionId
      )).isEqualTo("VALIDATED");
    } finally {
      jdbcTemplate.update("""
        INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
        VALUES ('rp-admin-quota-plan-retire', 'role-admin', 'perm-quota-plan-retire', CURRENT_TIMESTAMP)
        ON CONFLICT ("roleId", "permissionId") DO NOTHING
        """);
    }
  }

  @Test
  void distinctLegalPlanCodesNeverCollideThroughInternalIdentifiers() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    JsonNode dashed = data(post(
      "/api/v1/admin/quota-governance/plans/COLLISION-A/revisions",
      adminToken,
      revisionBody("短横线方案", 11, 11000, 1, 1, false, 11, 11000, 1, "create dashed code")
    ));
    JsonNode underscored = data(post(
      "/api/v1/admin/quota-governance/plans/COLLISION_A/revisions",
      adminToken,
      revisionBody("下划线方案", 12, 12000, 1, 1, false, 12, 12000, 1, "create underscored code")
    ));

    assertThat(dashed.path("planCode").asText()).isEqualTo("COLLISION-A");
    assertThat(underscored.path("planCode").asText()).isEqualTo("COLLISION_A");
    assertThat(dashed.path("revisionId").asText()).isNotEqualTo(underscored.path("revisionId").asText());
  }

  @Test
  void retiresAndReactivatesWithDistinctAuditedLifecycleCommands() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    String revisionId = createValidDraft(adminToken, "LIFECYCLE_GOV", "生命周期治理方案");
    postOk("/api/v1/admin/quota-governance/revisions/" + revisionId + "/validate", adminToken,
      "{\"reason\":\"validate lifecycle plan\"}");
    postOk("/api/v1/admin/quota-governance/revisions/" + revisionId + "/activate", adminToken,
      "{\"reason\":\"activate lifecycle plan\"}");

    JsonNode retired = postOk(
      "/api/v1/admin/quota-governance/revisions/" + revisionId + "/retire",
      adminToken,
      "{\"reason\":\"retire lifecycle plan\"}"
    );
    assertThat(retired.path("lifecycle").asText()).isEqualTo("RETIRED");
    JsonNode reactivated = postOk(
      "/api/v1/admin/quota-governance/revisions/" + revisionId + "/reactivate",
      adminToken,
      "{\"reason\":\"reactivate lifecycle plan\"}"
    );
    assertThat(reactivated.path("lifecycle").asText()).isEqualTo("ACTIVE");
    assertThat(jdbcTemplate.queryForList(
      "SELECT \"action\" FROM \"AuditLog\" WHERE \"targetId\" = ? ORDER BY \"createdAt\"",
      String.class,
      revisionId
    )).contains(
      "QUOTA_PLAN_REVISION_CREATED",
      "QUOTA_PLAN_REVISION_VALIDATED",
      "QUOTA_PLAN_REVISION_ACTIVATED",
      "QUOTA_PLAN_REVISION_RETIRED",
      "QUOTA_PLAN_REVISION_REACTIVATED"
    );
  }

  @Test
  void createsNonOverlappingAssignmentsAndRejectsOverlapAtTheBoundary() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    String accountId = accountId("user@example.com");
    String activeRevisionId = jdbcTemplate.queryForObject(
      "SELECT \"id\" FROM \"QuotaPlanRevision\" WHERE \"lifecycle\" = 'ACTIVE' ORDER BY \"id\" LIMIT 1",
      String.class
    );
    String body = """
      {"quotaPlanRevisionId":"%s","effectiveFrom":"2020-01-01T00:00:00Z",
       "effectiveTo":"2021-01-01T00:00:00Z","reason":"historical support assignment"}
      """.formatted(activeRevisionId);

    JsonNode created = data(post(
      "/api/v1/admin/quota-governance/accounts/" + accountId + "/assignments",
      adminToken,
      body
    ));
    assertThat(created.path("effectiveFrom").asText()).startsWith("2020-01-01T00:00:00");
    HttpResponse<String> conflict = post(
      "/api/v1/admin/quota-governance/accounts/" + accountId + "/assignments",
      adminToken,
      body.replace("historical support assignment", "overlapping assignment")
    );
    assertThat(conflict.statusCode()).as(conflict.body()).isEqualTo(409);
    assertThat(data(get(
      "/api/v1/admin/quota-governance/accounts/" + accountId + "/assignments",
      adminToken
    )).findValuesAsText("assignmentId")).contains(created.path("assignmentId").asText());
  }

  @Test
  void privilegedQuotaCommandsRejectExpiredPasswordStepUp() throws Exception {
    HttpResponse<String> login = loginResponse("admin@example.com", "Admin123456!");
    JsonNode authentication = data(login);
    String adminToken = authentication.path("accessToken").asText();
    String sessionId = authentication.at("/session/sessionId").asText();
    String revisionId = createValidDraft(adminToken, "STEP_UP_GOV", "二次认证方案");
    postOk("/api/v1/admin/quota-governance/revisions/" + revisionId + "/validate", adminToken,
      "{\"reason\":\"validate step-up plan\"}");
    jdbcTemplate.update(
      "UPDATE \"AuthSession\" SET \"stepUpAuthenticatedAt\" = CURRENT_TIMESTAMP - INTERVAL '11 minutes' WHERE \"id\" = ?",
      sessionId
    );

    HttpResponse<String> rejected = post(
      "/api/v1/admin/quota-governance/revisions/" + revisionId + "/activate",
      adminToken,
      "{\"reason\":\"expired step-up must fail\"}"
    );
    assertThat(rejected.statusCode()).isEqualTo(403);
    assertThat(JSON.readTree(rejected.body()).path("code").asText()).isEqualTo("STEP_UP_REQUIRED");
  }

  @Test
  void serializesConcurrentActivationAndNeverExposesProviderConnectionFields() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    String firstRevisionId = createValidDraft(adminToken, "CONCURRENT_GOV", "并发治理方案");
    String secondRevisionId = data(post(
      "/api/v1/admin/quota-governance/plans/CONCURRENT_GOV/revisions",
      adminToken,
      revisionBody("并发治理方案", 21, 42000, 2, 4, false, 21, 42000, 2, "create concurrent r2")
    )).path("revisionId").asText();
    postOk("/api/v1/admin/quota-governance/revisions/" + firstRevisionId + "/validate", adminToken,
      "{\"reason\":\"validate concurrent plan one\"}");
    postOk("/api/v1/admin/quota-governance/revisions/" + secondRevisionId + "/validate", adminToken,
      "{\"reason\":\"validate concurrent plan two\"}");
    CountDownLatch start = new CountDownLatch(1);
    CompletableFuture<Integer> first = CompletableFuture.supplyAsync(() -> activateAfter(start, adminToken, firstRevisionId));
    CompletableFuture<Integer> second = CompletableFuture.supplyAsync(() -> activateAfter(start, adminToken, secondRevisionId));
    start.countDown();
    assertThat(List.of(first.join(), second.join())).containsOnly(200);
    assertThat(jdbcTemplate.queryForObject(
      """
      SELECT COUNT(*) FROM "QuotaPlanRevision" revision
      JOIN "QuotaPlan" plan ON plan."id" = revision."quotaPlanId"
      WHERE plan."code" = 'CONCURRENT_GOV' AND revision."lifecycle" = 'ACTIVE'
      """,
      Integer.class
    )).isEqualTo(1);

    String responseBody = get("/api/v1/admin/quota-governance/plans", adminToken).body();
    assertThat(responseBody).doesNotContainIgnoringCase("credential", "apiKey", "baseUrl", "endpoint");
  }

  private int activateAfter(CountDownLatch start, String token, String revisionId) {
    try {
      start.await();
      return post(
        "/api/v1/admin/quota-governance/revisions/" + revisionId + "/activate",
        token,
        "{\"reason\":\"concurrent activation probe\"}"
      ).statusCode();
    } catch (Exception exception) {
      throw new IllegalStateException(exception);
    }
  }

  private String createValidDraft(String adminToken, String planCode, String planName) throws Exception {
    return data(post(
      "/api/v1/admin/quota-governance/plans/" + planCode + "/revisions",
      adminToken,
      revisionBody(planName, 20, 40000, 2, 4, false, 20, 40000, 2, "create " + planCode)
    )).path("revisionId").asText();
  }

  private JsonNode postOk(String path, String token, String body) throws Exception {
    return data(post(path, token, body));
  }

  private String revisionBody(
    String planName,
    int dailyTurns,
    int dailyTokens,
    int characters,
    int adventures,
    boolean customWorld,
    long generationLimit,
    long tokenLimit,
    long concurrentLimit,
    String reason
  ) {
    return """
      {
        "planName":"%s",
        "dailyTurnLimit":%d,
        "dailyTokenLimit":%d,
        "maxCharacterCount":%d,
        "maxActiveAdventureCount":%d,
        "canUploadCustomWorld":%s,
        "eligibleModelProfileCodes":["STANDARD_LOCAL"],
        "limits":[
          {"metric":"GENERATION_COUNT","windowUnit":"DAY","windowSize":1,"limitAmount":%d},
          {"metric":"TOKEN_COUNT","windowUnit":"DAY","windowSize":1,"limitAmount":%d},
          {"metric":"CONCURRENT_ATTEMPTS","windowUnit":"CONCURRENT","windowSize":1,"limitAmount":%d}
        ],
        "reason":"%s"
      }
      """.formatted(
      planName,
      dailyTurns,
      dailyTokens,
      characters,
      adventures,
      customWorld,
      generationLimit,
      tokenLimit,
      concurrentLimit,
      reason
    );
  }

  private void publishIfDraft(String adminToken, String revisionId) throws Exception {
    String lifecycle = jdbcTemplate.queryForObject(
      "SELECT \"lifecycle\"::text FROM \"QuotaPlanRevision\" WHERE \"id\" = ?",
      String.class,
      revisionId
    );
    if ("DRAFT".equals(lifecycle)) {
      data(post(
        "/api/v1/admin/quota-governance/revisions/" + revisionId + "/validate",
        adminToken,
        "{\"reason\":\"publish fixture assignment\"}"
      ));
      lifecycle = "VALIDATED";
    }
    if ("VALIDATED".equals(lifecycle)) {
      data(post(
        "/api/v1/admin/quota-governance/revisions/" + revisionId + "/activate",
        adminToken,
        "{\"reason\":\"activate fixture assignment\"}"
      ));
    }
  }

  private String accountId(String email) {
    return jdbcTemplate.queryForObject("SELECT \"id\" FROM \"User\" WHERE \"email\" = ?", String.class, email);
  }

  private String currentAssignmentSql() {
    return """
      SELECT "quotaPlanRevisionId"
      FROM "QuotaPlanAssignment"
      WHERE "userId" = ?
        AND "effectiveFrom" <= CURRENT_TIMESTAMP
        AND ("effectiveTo" IS NULL OR "effectiveTo" > CURRENT_TIMESTAMP)
      ORDER BY "effectiveFrom" DESC
      LIMIT 1
      """;
  }

  private String login(String email, String password) throws Exception {
    HttpResponse<String> response = loginResponse(email, password);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return data(response).path("accessToken").asText();
  }

  private HttpResponse<String> loginResponse(String email, String password) throws Exception {
    return post(
      "/api/v1/auth/login",
      null,
      "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"
    );
  }

  private JsonNode data(HttpResponse<String> response) throws Exception {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return JSON.readTree(response.body()).path("data");
  }

  private HttpResponse<String> post(String path, String token, String body) throws Exception {
    HttpRequest.Builder request = HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json");
    if (token != null) request.header("Authorization", "Bearer " + token);
    return client().send(
      request.POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build(),
      HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
    );
  }

  private HttpResponse<String> get(String path, String token) throws Exception {
    HttpRequest.Builder request = HttpRequest.newBuilder(uri(path));
    if (token != null) request.header("Authorization", "Bearer " + token);
    return client().send(request.GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
  }

  private HttpClient client() {
    return HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
  }

  private URI uri(String path) {
    return URI.create("http://127.0.0.1:" + port + path);
  }
}

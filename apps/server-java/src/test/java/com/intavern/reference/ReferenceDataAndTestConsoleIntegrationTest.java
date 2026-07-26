package com.intavern.reference;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.auth.AccountMailDeliveryJobRunner;
import com.intavern.auth.MailCapabilityHealth;
import com.intavern.reference.persistence.ConfigurationRevisionRecord;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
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
class ReferenceDataAndTestConsoleIntegrationTest {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

  @LocalServerPort
  private int port;

  @Autowired
  private ReferenceDataService referenceDataService;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @Autowired
  private MailCapabilityHealth mailCapabilityHealth;

  @Autowired
  private AccountMailDeliveryJobRunner mailJobRunner;

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("intavern.test-console.enabled", () -> "true");
    registry.add("intavern.fixtures.enabled", () -> "true");
  }

  @Test
  void importsTheOfficialWorldIdempotentlyAndResolvesCredentialFreeActiveData() throws Exception {
    JsonNode manifest;
    try (var input = new ClassPathResource("reference/worlds/emberfall-v1.json").getInputStream()) {
      manifest = OBJECT_MAPPER.readTree(input);
    }

    ConfigurationRevisionRecord imported = referenceDataService.importOfficialWorld(manifest);
    assertThat(imported.lifecycle()).isIn(ConfigurationLifecycle.VALIDATED, ConfigurationLifecycle.ACTIVE);
    assertThat(referenceDataService.importOfficialWorld(manifest).lifecycle()).isEqualTo(imported.lifecycle());
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"WorldRevision\" WHERE \"worldId\" = 'world-emberfall'",
      Integer.class
    )).isEqualTo(1);

    String adminToken = login("admin@example.com", "Admin123456!");
    publishInitialConfiguration(adminToken);
    HttpResponse<String> response = authorizedGet(
      "/api/v1/admin/reference-data/active?worldCode=EMBERFALL&modelProfileCode=STANDARD_LOCAL&quotaPlanCode=FREE",
      adminToken
    );

    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode body = OBJECT_MAPPER.readTree(response.body()).at("/data");
    assertThat(body.at("/world/revisionId").asText()).isEqualTo("world-emberfall-r1");
    assertThat(body.at("/modelProfile/revisionId").asText()).isEqualTo("model-profile-standard-local-r1");
    assertThat(body.at("/generationPolicy/releaseId").asText()).isEqualTo("generation-policy-baseline-r1");
    assertThat(body.at("/quotaPlan/revisionId").asText()).isEqualTo("quota-free-r1");
    assertThat(response.body()).doesNotContain("apiKey").doesNotContain("credential").doesNotContain("secret");
  }

  @Test
  void protectsReferenceDataAndTestConsoleWithDedicatedPermissions() throws Exception {
    assertThat(get("/api/v1/admin/test-console").statusCode()).isEqualTo(401);
    String testerToken = login("tester@example.com", "Tester123456!");
    assertThat(authorizedGet("/api/v1/admin/test-console", testerToken).statusCode()).isEqualTo(403);

    String adminToken = login("admin@example.com", "Admin123456!");
    HttpResponse<String> status = authorizedGet("/api/v1/admin/test-console", adminToken);
    assertThat(status.statusCode()).isEqualTo(200);
    JsonNode body = OBJECT_MAPPER.readTree(status.body()).at("/data");
    assertThat(body.at("/catalog").isArray()).isTrue();
    assertThat(body.at("/catalog").toString()).contains("FAKE_LLM_SUCCESS").contains("BROWSER_OLLAMA");
    assertThat(body.at("/fixtureCatalog").toString()).contains("M1_CLEAN").contains("M1_ACTIVE");

    HttpResponse<String> me = authorizedGet("/api/v1/auth/me", adminToken);
    assertThat(OBJECT_MAPPER.readTree(me.body()).at("/data/capabilities/menus").toString())
      .contains("reference-data")
      .contains("test-console");

    HttpResponse<String> detail = authorizedGet(
      "/api/v1/admin/reference-data/revisions/world-revision/world-emberfall-r1",
      adminToken
    );
    assertThat(detail.statusCode()).isEqualTo(200);
    assertThat(OBJECT_MAPPER.readTree(detail.body()).at("/data/content/worldCode").asText())
      .isEqualTo("EMBERFALL");
  }

  @Test
  void revisionDetailExposesTheCompleteQuotaPlanPolicy() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");

    HttpResponse<String> detail = authorizedGet(
      "/api/v1/admin/reference-data/revisions/quota-plan-revision/quota-free-r1",
      adminToken
    );

    assertThat(detail.statusCode()).isEqualTo(200);
    JsonNode content = OBJECT_MAPPER.readTree(detail.body()).at("/data/content");
    assertThat(content.has("canUploadCustomWorld")).isTrue();
    assertThat(content.at("/canUploadCustomWorld").asBoolean()).isFalse();
  }

  @Test
  void lifecycleCommandsRetireAndReactivateWithoutEditingTheRevision() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    publishRevision(adminToken, "WORLD_REVISION", "world-emberfall-r1");

    HttpResponse<String> retired = post(
      "/api/v1/admin/reference-data/revisions/world-revision/world-emberfall-r1/retire",
      adminToken,
      null
    );
    assertThat(retired.statusCode()).isEqualTo(200);
    assertThat(OBJECT_MAPPER.readTree(retired.body()).at("/data/lifecycle").asText()).isEqualTo("RETIRED");

    HttpResponse<String> active = post(
      "/api/v1/admin/reference-data/revisions/world-revision/world-emberfall-r1/activate",
      adminToken,
      null
    );
    assertThat(active.statusCode()).isEqualTo(200);
    assertThat(OBJECT_MAPPER.readTree(active.body()).at("/data/lifecycle").asText()).isEqualTo("ACTIVE");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AuditLog\" WHERE \"targetId\" = 'world-emberfall-r1'",
      Integer.class
    )).isGreaterThanOrEqualTo(4);
  }

  @Test
  void activationAndRetirementRequirePasswordStepUpWithinTenMinutes() throws Exception {
    HttpResponse<String> login = loginResponse("admin@example.com", "Admin123456!");
    String adminToken = OBJECT_MAPPER.readTree(login.body()).at("/data/accessToken").asText();
    String sessionId = OBJECT_MAPPER.readTree(login.body()).at("/data/session/sessionId").asText();
    publishRevision(adminToken, "WORLD_REVISION", "world-emberfall-r1");

    jdbcTemplate.update(
      "UPDATE \"AuthSession\" SET \"stepUpAuthenticatedAt\" = CURRENT_TIMESTAMP - INTERVAL '11 minutes' WHERE \"id\" = ?",
      sessionId
    );

    HttpResponse<String> rejected = post(
      "/api/v1/admin/reference-data/revisions/world-revision/world-emberfall-r1/retire",
      adminToken,
      null
    );
    assertThat(rejected.statusCode()).isEqualTo(403);
    assertThat(OBJECT_MAPPER.readTree(rejected.body()).at("/code").asText()).isEqualTo("STEP_UP_REQUIRED");
  }

  @Test
  void refreshDoesNotExtendPasswordStepUp() throws Exception {
    HttpResponse<String> login = loginResponse("admin@example.com", "Admin123456!");
    JsonNode loginBody = OBJECT_MAPPER.readTree(login.body());
    String sessionId = loginBody.at("/data/session/sessionId").asText();
    String refreshCookie = login.headers().firstValue("set-cookie").orElseThrow().split(";", 2)[0];
    publishRevision(loginBody.at("/data/accessToken").asText(), "WORLD_REVISION", "world-emberfall-r1");
    jdbcTemplate.update(
      "UPDATE \"AuthSession\" SET \"stepUpAuthenticatedAt\" = CURRENT_TIMESTAMP - INTERVAL '11 minutes' WHERE \"id\" = ?",
      sessionId
    );

    HttpResponse<String> refresh = client().send(
      HttpRequest.newBuilder(uri("/api/v1/auth/refresh"))
        .header("Cookie", refreshCookie)
        .header("Origin", "http://localhost:5173")
        .POST(HttpRequest.BodyPublishers.noBody())
        .build(),
      HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
    );
    assertThat(refresh.statusCode()).isEqualTo(200);
    String rotatedAccessToken = OBJECT_MAPPER.readTree(refresh.body()).at("/data/accessToken").asText();

    HttpResponse<String> rejected = post(
      "/api/v1/admin/reference-data/revisions/world-revision/world-emberfall-r1/retire",
      rotatedAccessToken,
      null
    );
    assertThat(rejected.statusCode()).isEqualTo(403);
    assertThat(OBJECT_MAPPER.readTree(rejected.body()).at("/code").asText()).isEqualTo("STEP_UP_REQUIRED");
  }

  @Test
  void activatingARevisionAuditsTheSiblingRetirementSeparately() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    publishRevision(adminToken, "WORLD_REVISION", "world-emberfall-r1");
    jdbcTemplate.update("""
      INSERT INTO "WorldRevision" (
        "id", "worldId", "revisionNo", "schemaVersion", "lifecycle", "contentHash", "manifestJson",
        "validatedAt", "createdAt", "updatedAt"
      )
      SELECT
        'world-emberfall-r2', "worldId", 2, "schemaVersion", 'VALIDATED', 'sha256:emberfall-r2',
        jsonb_set("manifestJson", '{revisionNo}', '2'), CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
      FROM "WorldRevision" WHERE "id" = 'world-emberfall-r1'
      ON CONFLICT ("id") DO NOTHING
      """);
    HttpResponse<String> activated = post(
      "/api/v1/admin/reference-data/revisions/world-revision/world-emberfall-r2/activate",
      adminToken,
      null
    );

    assertThat(activated.statusCode()).isEqualTo(200);
    assertThat(jdbcTemplate.queryForList("""
      SELECT "action" || ':' || "targetId"
      FROM "AuditLog"
      WHERE "targetId" IN ('world-emberfall-r1', 'world-emberfall-r2')
        AND "action" IN ('REFERENCE_CONFIGURATION_ACTIVE', 'REFERENCE_CONFIGURATION_RETIRED')
      ORDER BY "createdAt", "action", "targetId"
      """, String.class)).contains(
        "REFERENCE_CONFIGURATION_RETIRED:world-emberfall-r1",
        "REFERENCE_CONFIGURATION_ACTIVE:world-emberfall-r2"
      );
  }

  @Test
  void validationRejectsSemanticallyInvalidModelRoutesPoliciesAndQuota() throws Exception {
    jdbcTemplate.update("""
      INSERT INTO "ModelProfile" ("id", "code", "name", "createdAt", "updatedAt")
      VALUES ('model-profile-invalid-test', 'INVALID_TEST', 'Invalid test profile', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
      ON CONFLICT ("id") DO NOTHING
      """);
    jdbcTemplate.update("""
      INSERT INTO "ModelProfileRevision" (
        "id", "modelProfileId", "revisionNo", "lifecycle", "profileKind", "capabilityTier",
        "outputContract", "providerRouteCodesJson", "contentHash", "createdAt", "updatedAt"
      ) VALUES (
        'model-profile-invalid-test-r1', 'model-profile-invalid-test', 1, 'DRAFT', 'DEPLOYMENT_REGISTERED',
        'STANDARD', 'narrative-json-v1', '[]', 'sha256:invalid-model-test', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
      ) ON CONFLICT ("id") DO NOTHING
      """);
    jdbcTemplate.update("""
      INSERT INTO "GenerationPolicy" ("id", "code", "name", "createdAt", "updatedAt")
      VALUES ('generation-policy-invalid-test', 'INVALID_TEST', 'Invalid test policy', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
      ON CONFLICT ("id") DO NOTHING
      """);
    jdbcTemplate.update("""
      INSERT INTO "GenerationPolicyRelease" (
        "id", "generationPolicyId", "releaseNo", "lifecycle", "worldSchemaVersion", "outputContract",
        "rulesJson", "contentHash", "createdAt", "updatedAt"
      ) VALUES (
        'generation-policy-invalid-test-r1', 'generation-policy-invalid-test', 1, 'DRAFT', 'unknown.world.v1',
        'unknown-output-v1', '{"maxProviderRequests":3,"requiresStructuredOutput":false}',
        'sha256:invalid-policy-test', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
      ) ON CONFLICT ("id") DO NOTHING
      """);
    jdbcTemplate.update("""
      INSERT INTO "QuotaPlanRevision" (
        "id", "quotaPlanId", "revisionNo", "lifecycle", "dailyTurnLimit", "dailyTokenLimit",
        "maxCharacterCount", "maxActiveAdventureCount", "canUploadCustomWorld",
        "eligibleModelProfileCodesJson", "contentHash", "createdAt", "updatedAt"
      ) VALUES (
        'quota-free-invalid-test-r99', 'quota-free', 99, 'DRAFT', -1, 0, 0, 0, false,
        '["MISSING_PROFILE"]', 'sha256:invalid-quota-test', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
      ) ON CONFLICT ("id") DO NOTHING
      """);
    String adminToken = login("admin@example.com", "Admin123456!");

    for (String path : List.of(
      "/api/v1/admin/reference-data/revisions/model-profile-revision/model-profile-invalid-test-r1/validate",
      "/api/v1/admin/reference-data/revisions/generation-policy-release/generation-policy-invalid-test-r1/validate",
      "/api/v1/admin/reference-data/revisions/quota-plan-revision/quota-free-invalid-test-r99/validate"
    )) {
      HttpResponse<String> rejected = post(path, adminToken, null);
      assertThat(rejected.statusCode()).isEqualTo(400);
      assertThat(OBJECT_MAPPER.readTree(rejected.body()).at("/code").asText()).isEqualTo("VALIDATION_FAILED");
    }
  }

  @Test
  void emailBypassIsActivatedThroughAnExpiringTestScenario() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    publishRevision(adminToken, "QUOTA_PLAN_REVISION", "quota-free-r1");
    HttpResponse<String> activated = post(
      "/api/v1/admin/test-console/scenarios/email-verification-bypass",
      adminToken,
      "{\"scope\":\"global\",\"ttlSeconds\":60,\"parameters\":{}}"
    );
    assertThat(activated.statusCode()).isEqualTo(200);

    HttpResponse<String> registration = post(
      "/api/v1/auth/register",
      null,
      "{\"email\":\"scenario-player@example.com\",\"password\":\"Scenario123456!\",\"nickname\":\"scenario\"}"
    );
    assertThat(registration.statusCode()).as(registration.body()).isEqualTo(200);
    JsonNode registrationBody = OBJECT_MAPPER.readTree(registration.body());
    assertThat(registrationBody.at("/data/verificationRequired").asBoolean()).isFalse();
    assertThat(registrationBody.at("/data/account/status").asText()).isEqualTo("ACTIVE");
  }

  @Test
  void oneShotMailFailureFlowsFromTestConsoleToDeliveryStateAndCapabilityHealth() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    String accountId = jdbcTemplate.queryForObject(
      "SELECT \"id\" FROM \"User\" WHERE \"email\" = 'user@example.com'",
      String.class
    );
    HttpResponse<String> activated = post(
      "/api/v1/admin/test-console/scenarios/mail-transient-failure",
      adminToken,
      "{\"scope\":\"global\",\"ttlSeconds\":60,\"parameters\":{}}"
    );
    assertThat(activated.statusCode()).as(activated.body()).isEqualTo(200);

    HttpResponse<String> requested = post(
      "/api/v1/auth/password-reset-requests",
      null,
      "{\"email\":\"user@example.com\"}"
    );
    assertThat(requested.statusCode()).as(requested.body()).isEqualTo(200);

    String deliveryId = jdbcTemplate.queryForObject("""
      SELECT "id"
      FROM "AccountMailDelivery"
      WHERE "userId" = ? AND "kind" = 'PASSWORD_RESET'
      ORDER BY "createdAt" DESC, "id" DESC
      LIMIT 1
      """, String.class, accountId);
    assertThat(mailJobRunner.runDelivery(deliveryId)).isTrue();
    assertThat(jdbcTemplate.queryForMap("""
      SELECT "status", "failureClass", "lastErrorCode"
      FROM "AccountMailDelivery"
      WHERE "id" = ?
      """, deliveryId))
      .containsEntry("status", "PENDING")
      .containsEntry("failureClass", null)
      .containsEntry("lastErrorCode", null);
    assertThat(jdbcTemplate.queryForMap("""
      SELECT "status", "lastFailureClass", "lastErrorCode"
      FROM "AccountMailDeliveryJob"
      WHERE "deliveryId" = ?
      """, deliveryId))
      .containsEntry("status", "READY")
      .containsEntry("lastFailureClass", "TRANSIENT")
      .containsEntry("lastErrorCode", "TEST_MAIL_TRANSIENT");
    assertThat(mailCapabilityHealth.snapshot().status())
      .isEqualTo(MailCapabilityHealth.Status.DEGRADED);
    assertThat(mailCapabilityHealth.snapshot().reason())
      .isEqualTo(MailCapabilityHealth.Reason.DELIVERY_FAILED);

    JsonNode console = OBJECT_MAPPER.readTree(authorizedGet(
      "/api/v1/admin/test-console",
      adminToken
    ).body()).at("/data");
    assertThat(console.at("/activeScenarios").toString()).doesNotContain("MAIL_TRANSIENT_FAILURE");
  }

  @Test
  void m1FixtureRestoresControlledAccountsThroughTheApplicationFlow() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    jdbcTemplate.update("""
      UPDATE "User"
      SET "status" = 'DISABLED', "passwordHash" = 'invalid-fixture-hash', "nickname" = 'changed'
      WHERE "id" = 'user-normal'
      """);
    jdbcTemplate.update("DELETE FROM \"UserRoleAssignment\" WHERE \"userId\" = 'user-normal'");

    HttpResponse<String> restored = post(
      "/api/v1/admin/test-console/fixtures/m1-clean",
      adminToken,
      null
    );

    assertThat(restored.statusCode()).isEqualTo(200);
    assertThat(OBJECT_MAPPER.readTree(restored.body()).at("/data/restoredAccounts").asInt())
      .isEqualTo(3);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"status\"::text FROM \"User\" WHERE \"id\" = 'user-normal'",
      String.class
    )).isEqualTo("ACTIVE");
    assertThat(jdbcTemplate.queryForList("""
      SELECT role."code"
      FROM "UserRoleAssignment" assignment
      JOIN "RoleDefinition" role ON role."id" = assignment."roleId"
      WHERE assignment."userId" = 'user-normal'
      """, String.class)).containsExactly("USER");
    assertThat(loginResponse("user@example.com", "User123456!").statusCode()).isEqualTo(200);
  }

  private void publishInitialConfiguration(String adminToken) throws Exception {
    publishRevision(adminToken, "WORLD_REVISION", "world-emberfall-r1");
    publishRevision(adminToken, "MODEL_PROFILE_REVISION", "model-profile-standard-local-r1");
    publishRevision(adminToken, "GENERATION_POLICY_RELEASE", "generation-policy-baseline-r1");
    publishRevision(adminToken, "QUOTA_PLAN_REVISION", "quota-free-r1");
    publishRevision(adminToken, "QUOTA_PLAN_REVISION", "quota-tester-full-r1");
    publishRevision(adminToken, "QUOTA_PLAN_REVISION", "quota-admin-full-r1");
  }

  private void publishRevision(String adminToken, String kind, String id) throws Exception {
    JsonNode revisions = OBJECT_MAPPER.readTree(authorizedGet(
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
    if ("VALIDATED".equals(lifecycle) || "RETIRED".equals(lifecycle)) {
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
        "{\"reason\":\"prepare reference data fixture\"}").statusCode()).isEqualTo(200);
      lifecycle = "VALIDATED";
    }
    if ("VALIDATED".equals(lifecycle) || "RETIRED".equals(lifecycle)) {
      String action = "RETIRED".equals(lifecycle) ? "reactivate" : "activate";
      assertThat(post("/api/v1/admin/generation-governance/" + resource + "/" + id + "/" + action, token,
        "{\"reason\":\"publish reference data fixture\"}").statusCode()).isEqualTo(200);
    }
  }

  private void publishQuotaRevision(String adminToken, String id, String lifecycle) throws Exception {
    if ("DRAFT".equals(lifecycle)) {
      assertThat(post("/api/v1/admin/quota-governance/revisions/" + id + "/validate", adminToken,
        "{\"reason\":\"prepare reference data fixture\"}").statusCode()).isEqualTo(200);
      lifecycle = "VALIDATED";
    }
    if ("VALIDATED".equals(lifecycle) || "RETIRED".equals(lifecycle)) {
      String action = "RETIRED".equals(lifecycle) ? "reactivate" : "activate";
      assertThat(post("/api/v1/admin/quota-governance/revisions/" + id + "/" + action, adminToken,
        "{\"reason\":\"publish reference data fixture\"}").statusCode()).isEqualTo(200);
    }
  }

  private String login(String email, String password) throws Exception {
    HttpResponse<String> response = loginResponse(email, password);
    assertThat(response.statusCode()).isEqualTo(200);
    return OBJECT_MAPPER.readTree(response.body()).at("/data/accessToken").asText();
  }

  private HttpResponse<String> loginResponse(String email, String password) throws Exception {
    return post(
      "/api/v1/auth/login",
      null,
      "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"
    );
  }

  private HttpResponse<String> get(String path) throws Exception {
    return client().send(
      HttpRequest.newBuilder(uri(path)).GET().build(),
      HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
    );
  }

  private HttpResponse<String> authorizedGet(String path, String token) throws Exception {
    return client().send(
      HttpRequest.newBuilder(uri(path)).header("Authorization", "Bearer " + token).GET().build(),
      HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
    );
  }

  private HttpResponse<String> post(String path, String token, String body) throws Exception {
    HttpRequest.Builder request = HttpRequest.newBuilder(uri(path));
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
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

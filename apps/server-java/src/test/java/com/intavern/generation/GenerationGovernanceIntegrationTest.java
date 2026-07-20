package com.intavern.generation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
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

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GenerationGovernanceIntegrationTest {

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
    registry.add("intavern.generation-governance.registered-provider-routes", () -> "local-primary");
  }

  @Test
  void protectsCredentialFreeGenerationGovernanceAndProjectsRegisteredRouteHealth() throws Exception {
    assertThat(get("/api/v1/admin/generation-governance/workspace", null).statusCode()).isEqualTo(401);
    String testerToken = login("tester@example.com", "Tester123456!");
    assertThat(get("/api/v1/admin/generation-governance/workspace", testerToken).statusCode()).isEqualTo(403);

    String adminToken = login("admin@example.com", "Admin123456!");
    HttpResponse<String> response = get("/api/v1/admin/generation-governance/workspace", adminToken);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    JsonNode body = data(response);
    assertThat(body.path("providerRoutes").findValuesAsText("routeCode"))
      .containsExactly("local-primary");
    assertThat(body.path("providerRoutes").get(0).path("health").asText()).isEqualTo("UNKNOWN");
    assertThat(response.body()).doesNotContainIgnoringCase(
      "apiKey", "credential", "secret", "baseUrl", "endpoint"
    );
  }

  @Test
  void rejectsProviderEndpointsAndCredentialsInsteadOfIgnoringUnknownAdminFields() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    HttpResponse<String> rejected = post(
      "/api/v1/admin/generation-governance/model-profiles/UNSAFE_INPUT/revisions",
      adminToken,
      """
        {
          "profileName":"Unsafe input probe",
          "capabilityTier":"STANDARD",
          "outputContract":"narrative-json-v1",
          "providerRouteCodes":["local-primary"],
          "maxTokensPerAttempt":4096,
          "reason":"reject connection fields",
          "baseUrl":"https://attacker.example/v1",
          "apiKey":"must-not-be-accepted"
        }
        """
    );

    assertThat(rejected.statusCode()).as(rejected.body()).isEqualTo(400);
    assertThat(JSON.readTree(rejected.body()).path("code").asText()).isEqualTo("VALIDATION_FAILED");
    assertThat(data(get("/api/v1/admin/generation-governance/workspace", adminToken))
      .path("modelProfileRevisions").findValuesAsText("profileCode"))
      .doesNotContain("UNSAFE_INPUT");

    HttpResponse<String> policyRejected = post(
      "/api/v1/admin/generation-governance/generation-policies/UNSAFE_POLICY/releases",
      adminToken,
      """
        {
          "policyName":"Unsafe policy input probe",
          "worldSchemaVersion":"intavern.world.v1",
          "outputContract":"narrative-json-v1",
          "rules":{
            "maxProviderRequests":2,
            "requiresStructuredOutput":true,
            "apiKey":"must-not-be-accepted"
          },
          "reason":"reject nested connection fields"
        }
        """
    );
    assertThat(policyRejected.statusCode()).as(policyRejected.body()).isEqualTo(400);
    assertThat(JSON.readTree(policyRejected.body()).path("code").asText()).isEqualTo("VALIDATION_FAILED");
    assertThat(data(get("/api/v1/admin/generation-governance/workspace", adminToken))
      .path("generationPolicyReleases").findValuesAsText("policyCode"))
      .doesNotContain("UNSAFE_POLICY");
  }

  @Test
  void governsImmutableModelProfileRevisionsThroughDedicatedLifecycleCommands() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    JsonNode draft = data(post(
      "/api/v1/admin/generation-governance/model-profiles/BALANCED/revisions",
      adminToken,
      modelProfileBody("均衡档位", "STANDARD", "local-primary", "create balanced profile")
    ));
    String revisionId = draft.path("revisionId").asText();
    assertThat(draft.path("lifecycle").asText()).isEqualTo("DRAFT");
    assertThat(draft.path("outputContract").asText()).isEqualTo("narrative-json-v1");
    assertThat(draft.path("providerRouteCodes").findValuesAsText("routeCode")).isEmpty();
    assertThat(draft.path("providerRouteCodes").findValuesAsText("textValue")).isEmpty();
    assertThat(draft.path("providerRouteCodes").get(0).asText()).isEqualTo("local-primary");

    assertThat(post(
      "/api/v1/admin/reference-data/revisions/model-profile-revision/" + revisionId + "/validate",
      adminToken,
      ""
    ).statusCode()).isEqualTo(400);
    assertThat(postOk(
      "/api/v1/admin/generation-governance/model-profile-revisions/" + revisionId + "/validate",
      adminToken,
      "{\"reason\":\"validate deployment route compatibility\"}"
    ).path("lifecycle").asText()).isEqualTo("VALIDATED");
    assertThat(postOk(
      "/api/v1/admin/generation-governance/model-profile-revisions/" + revisionId + "/activate",
      adminToken,
      "{\"reason\":\"publish balanced profile\"}"
    ).path("lifecycle").asText()).isEqualTo("ACTIVE");
    assertThat(postOk(
      "/api/v1/admin/generation-governance/model-profile-revisions/" + revisionId + "/retire",
      adminToken,
      "{\"reason\":\"retire balanced profile\"}"
    ).path("lifecycle").asText()).isEqualTo("RETIRED");
    assertThat(postOk(
      "/api/v1/admin/generation-governance/model-profile-revisions/" + revisionId + "/reactivate",
      adminToken,
      "{\"reason\":\"restore balanced profile\"}"
    ).path("lifecycle").asText()).isEqualTo("ACTIVE");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AuditLog\" WHERE \"targetType\" = 'MODEL_PROFILE_REVISION' AND \"targetId\" = ?",
      Integer.class, revisionId
    )).isEqualTo(5);

    JsonNode invalid = data(post(
      "/api/v1/admin/generation-governance/model-profiles/UNKNOWN_ROUTE/revisions",
      adminToken,
      modelProfileBody("未知路由档位", "STANDARD", "not-registered", "create invalid route probe")
    ));
    HttpResponse<String> rejected = post(
      "/api/v1/admin/generation-governance/model-profile-revisions/"
        + invalid.path("revisionId").asText() + "/validate",
      adminToken,
      "{\"reason\":\"unknown route must not publish\"}"
    );
    assertThat(rejected.statusCode()).as(rejected.body()).isEqualTo(400);
    assertThat(data(get("/api/v1/admin/generation-governance/workspace", adminToken))
      .path("modelProfileRevisions").findValuesAsText("revisionId"))
      .contains(revisionId, invalid.path("revisionId").asText());
  }

  @Test
  void governsCompatibleGenerationPolicyReleasesThroughDedicatedLifecycleCommands() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    assertThat(post(
      "/api/v1/admin/test-console/fixtures/M1_ACTIVE", adminToken, ""
    ).statusCode()).isEqualTo(200);
    adminToken = login("admin@example.com", "Admin123456!");
    JsonNode draft = data(post(
      "/api/v1/admin/generation-governance/generation-policies/SAFETY_V2/releases",
      adminToken,
      policyBody("安全策略 V2", "intavern.world.v1", "narrative-json-v1", 2, true, "create safety policy")
    ));
    String releaseId = draft.path("releaseId").asText();
    assertThat(draft.path("lifecycle").asText()).isEqualTo("DRAFT");
    assertThat(post(
      "/api/v1/admin/reference-data/revisions/generation-policy-release/" + releaseId + "/validate",
      adminToken,
      ""
    ).statusCode()).isEqualTo(400);
    assertThat(postOk(
      "/api/v1/admin/generation-governance/generation-policy-releases/" + releaseId + "/validate",
      adminToken,
      "{\"reason\":\"validate world and output compatibility\"}"
    ).path("lifecycle").asText()).isEqualTo("VALIDATED");
    assertThat(postOk(
      "/api/v1/admin/generation-governance/generation-policy-releases/" + releaseId + "/activate",
      adminToken,
      "{\"reason\":\"publish safety policy\"}"
    ).path("lifecycle").asText()).isEqualTo("ACTIVE");
    assertThat(postOk(
      "/api/v1/admin/generation-governance/generation-policy-releases/" + releaseId + "/retire",
      adminToken,
      "{\"reason\":\"retire safety policy\"}"
    ).path("lifecycle").asText()).isEqualTo("RETIRED");
    assertThat(postOk(
      "/api/v1/admin/generation-governance/generation-policy-releases/" + releaseId + "/reactivate",
      adminToken,
      "{\"reason\":\"restore safety policy\"}"
    ).path("lifecycle").asText()).isEqualTo("ACTIVE");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AuditLog\" WHERE \"targetType\" = 'GENERATION_POLICY_RELEASE' AND \"targetId\" = ?",
      Integer.class, releaseId
    )).isEqualTo(5);

    JsonNode invalid = data(post(
      "/api/v1/admin/generation-governance/generation-policies/INCOMPATIBLE/releases",
      adminToken,
      policyBody("不兼容策略", "unknown.world.v9", "unknown-json-v9", 2, true, "create invalid policy")
    ));
    HttpResponse<String> rejected = post(
      "/api/v1/admin/generation-governance/generation-policy-releases/"
        + invalid.path("releaseId").asText() + "/validate",
      adminToken,
      "{\"reason\":\"incompatible policy must fail\"}"
    );
    assertThat(rejected.statusCode()).as(rejected.body()).isEqualTo(400);
    assertThat(data(get("/api/v1/admin/generation-governance/workspace", adminToken))
      .path("generationPolicyReleases").findValuesAsText("releaseId"))
      .contains(releaseId, invalid.path("releaseId").asText());
  }

  @Test
  void exposesCompleteProtectedAttemptDiagnosticsAndEvidenceBasedRouteHealth() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    assertThat(post(
      "/api/v1/admin/test-console/fixtures/M1_ACTIVE", adminToken, ""
    ).statusCode()).isEqualTo(200);
    adminToken = login("admin@example.com", "Admin123456!");
    assertThat(post(
      "/api/v1/admin/test-console/scenarios/fake-llm-success",
      adminToken,
      "{\"scope\":\"user-normal\",\"ttlSeconds\":60}"
    ).statusCode()).isEqualTo(200);
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = data(post(
      "/api/v1/adventures",
      playerToken,
      """
        {
          "worldRevisionId":"world-emberfall-r1",
          "modelProfileCode":"STANDARD_LOCAL",
          "character":{
            "name":"Diagnostic Mira",
            "className":"Wayfarer",
            "bio":"A courier from the northern road.",
            "attributes":{"insight":3,"resolve":4,"vitality":3},
            "talentIds":[]
          }
        }
        """
    )).path("adventureId").asText();
    HttpResponse<String> opening = post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"generation-governance-diagnostic\",\"expectedVersion\":0}"
    );
    assertThat(opening.statusCode()).as(opening.body()).isEqualTo(200);

    HttpResponse<String> response = get(
      "/api/v1/admin/generation-governance/attempts?limit=20", adminToken
    );
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    JsonNode attempt = findAttempt(data(response), "generation-governance-diagnostic");
    assertThat(attempt.path("status").asText()).isEqualTo("SUCCEEDED");
    assertThat(attempt.path("durationMs").asLong()).isGreaterThanOrEqualTo(0);
    assertThat(attempt.at("/job/deliveryCount").asInt()).isGreaterThanOrEqualTo(1);
    assertThat(attempt.at("/quota/reservationStatus").asText()).isEqualTo("SETTLED");
    assertThat(attempt.at("/quota/usageTurnUnits").asInt()).isEqualTo(1);
    assertThat(attempt.at("/providerRequests/0/providerRouteCode").asText()).isEqualTo("local-primary");
    assertThat(attempt.at("/providerRequests/0/status").asText()).isEqualTo("ACCEPTED");
    assertThat(response.body()).doesNotContain(
      "promptSnapshot", "rawResponseText", "failureMessage"
    );

    JsonNode route = data(get(
      "/api/v1/admin/generation-governance/workspace", adminToken
    )).path("providerRoutes").get(0);
    assertThat(route.path("health").asText()).isEqualTo("HEALTHY");
    assertThat(route.path("successCount").asLong()).isGreaterThanOrEqualTo(1);
  }

  @Test
  void replacementRequiresRetirePermissionAndConcurrentActivationLeavesOneActiveRevision() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    String first = createProfileDraft(adminToken, "COMPOUND_PERMISSION", "first compound revision");
    postOk("/api/v1/admin/generation-governance/model-profile-revisions/" + first + "/validate", adminToken,
      "{\"reason\":\"validate first compound revision\"}");
    postOk("/api/v1/admin/generation-governance/model-profile-revisions/" + first + "/activate", adminToken,
      "{\"reason\":\"activate first compound revision\"}");
    String second = createProfileDraft(
      adminToken, "COMPOUND_PERMISSION", "FAST", "second compound revision"
    );
    postOk("/api/v1/admin/generation-governance/model-profile-revisions/" + second + "/validate", adminToken,
      "{\"reason\":\"validate second compound revision\"}");

    jdbcTemplate.update(
      "DELETE FROM \"RolePermission\" WHERE \"roleId\" = 'role-admin' AND \"permissionId\" = 'perm-model-profile-retire'"
    );
    try {
      String limitedToken = login("admin@example.com", "Admin123456!");
      HttpResponse<String> rejected = post(
        "/api/v1/admin/generation-governance/model-profile-revisions/" + second + "/activate",
        limitedToken,
        "{\"reason\":\"replacement requires retire permission\"}"
      );
      assertThat(rejected.statusCode()).as(rejected.body()).isEqualTo(403);
    } finally {
      jdbcTemplate.update("""
        INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
        VALUES ('rp-admin-model-profile-retire', 'role-admin', 'perm-model-profile-retire', CURRENT_TIMESTAMP)
        ON CONFLICT ("roleId", "permissionId") DO NOTHING
        """);
    }

    adminToken = login("admin@example.com", "Admin123456!");
    String concurrentOne = createProfileDraft(adminToken, "CONCURRENT_PROFILE", "concurrent revision one");
    String concurrentTwo = createProfileDraft(
      adminToken, "CONCURRENT_PROFILE", "FAST", "concurrent revision two"
    );
    postOk("/api/v1/admin/generation-governance/model-profile-revisions/" + concurrentOne + "/validate", adminToken,
      "{\"reason\":\"validate concurrent one\"}");
    postOk("/api/v1/admin/generation-governance/model-profile-revisions/" + concurrentTwo + "/validate", adminToken,
      "{\"reason\":\"validate concurrent two\"}");
    CountDownLatch start = new CountDownLatch(1);
    String concurrentToken = adminToken;
    CompletableFuture<Integer> one = CompletableFuture.supplyAsync(() -> activateAfter(start, concurrentToken, concurrentOne));
    CompletableFuture<Integer> two = CompletableFuture.supplyAsync(() -> activateAfter(start, concurrentToken, concurrentTwo));
    start.countDown();
    assertThat(List.of(one.join(), two.join())).containsOnly(200);
    long activeCount = 0;
    for (JsonNode revision : data(get("/api/v1/admin/generation-governance/workspace", adminToken))
      .path("modelProfileRevisions")) {
      if ("CONCURRENT_PROFILE".equals(revision.path("profileCode").asText())
        && "ACTIVE".equals(revision.path("lifecycle").asText())) activeCount++;
    }
    assertThat(activeCount).isEqualTo(1);
  }

  @Test
  void rejectsDuplicateModelProfileContentWithoutCreatingASecondRevision() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    createProfileDraft(adminToken, "DUPLICATE_PROFILE", "first immutable revision");

    HttpResponse<String> duplicate = post(
      "/api/v1/admin/generation-governance/model-profiles/DUPLICATE_PROFILE/revisions",
      adminToken,
      modelProfileBody(
        "Profile DUPLICATE_PROFILE", "STANDARD", "local-primary", "duplicate content probe"
      )
    );

    assertThat(duplicate.statusCode()).as(duplicate.body()).isEqualTo(409);
    assertThat(JSON.readTree(duplicate.body()).path("code").asText()).isEqualTo("CONFLICT");
    long revisionCount = 0;
    for (JsonNode revision : data(get(
      "/api/v1/admin/generation-governance/workspace", adminToken
    )).path("modelProfileRevisions")) {
      if ("DUPLICATE_PROFILE".equals(revision.path("profileCode").asText())) revisionCount++;
    }
    assertThat(revisionCount).isEqualTo(1);
  }

  @Test
  void privilegedGenerationCommandsRejectExpiredPasswordStepUp() throws Exception {
    HttpResponse<String> login = loginResponse("admin@example.com", "Admin123456!");
    JsonNode authentication = data(login);
    String adminToken = authentication.path("accessToken").asText();
    String sessionId = authentication.at("/session/sessionId").asText();
    String revisionId = createProfileDraft(adminToken, "STEP_UP_PROFILE", "step-up draft");
    postOk(
      "/api/v1/admin/generation-governance/model-profile-revisions/" + revisionId + "/validate",
      adminToken,
      "{\"reason\":\"validate step-up profile\"}"
    );
    jdbcTemplate.update(
      "UPDATE \"AuthSession\" SET \"stepUpAuthenticatedAt\" = CURRENT_TIMESTAMP - INTERVAL '11 minutes' "
        + "WHERE \"id\" = ?",
      sessionId
    );

    HttpResponse<String> rejected = post(
      "/api/v1/admin/generation-governance/model-profile-revisions/" + revisionId + "/activate",
      adminToken,
      "{\"reason\":\"expired step-up must fail\"}"
    );

    assertThat(rejected.statusCode()).as(rejected.body()).isEqualTo(403);
    assertThat(JSON.readTree(rejected.body()).path("code").asText()).isEqualTo("STEP_UP_REQUIRED");
  }

  private int activateAfter(CountDownLatch start, String token, String revisionId) {
    try {
      start.await();
      return post(
        "/api/v1/admin/generation-governance/model-profile-revisions/" + revisionId + "/activate",
        token,
        "{\"reason\":\"concurrent activation probe\"}"
      ).statusCode();
    } catch (Exception exception) {
      throw new IllegalStateException(exception);
    }
  }

  private String createProfileDraft(String token, String code, String reason) throws Exception {
    return createProfileDraft(token, code, "STANDARD", reason);
  }

  private String createProfileDraft(String token, String code, String tier, String reason) throws Exception {
    return postOk(
      "/api/v1/admin/generation-governance/model-profiles/" + code + "/revisions",
      token,
      modelProfileBody("Profile " + code, tier, "local-primary", reason)
    ).path("revisionId").asText();
  }

  private String policyBody(
    String name,
    String worldSchema,
    String outputContract,
    int maxRequests,
    boolean structured,
    String reason
  ) {
    return """
      {
        "policyName":"%s",
        "worldSchemaVersion":"%s",
        "outputContract":"%s",
        "rules":{"maxProviderRequests":%d,"requiresStructuredOutput":%s},
        "reason":"%s"
      }
      """.formatted(name, worldSchema, outputContract, maxRequests, structured, reason);
  }

  private String modelProfileBody(String name, String tier, String route, String reason) {
    return """
      {
        "profileName":"%s",
        "capabilityTier":"%s",
        "outputContract":"narrative-json-v1",
        "providerRouteCodes":["%s"],
        "maxTokensPerAttempt":4096,
        "reason":"%s"
      }
      """.formatted(name, tier, route, reason);
  }

  private JsonNode findAttempt(JsonNode attempts, String commandId) {
    for (JsonNode attempt : attempts) {
      if (commandId.equals(attempt.path("commandId").asText())) return attempt;
    }
    throw new AssertionError("Missing Generation Attempt " + commandId);
  }

  private JsonNode postOk(String path, String token, String body) throws Exception {
    HttpResponse<String> response = post(path, token, body);
    assertThat(response.statusCode())
      .as("path=%s headers=%s body=%s", path, response.headers().map(), response.body())
      .isEqualTo(200);
    assertThat(response.headers().firstValue("Content-Type").orElse(""))
      .as("path=%s headers=%s body=%s", path, response.headers().map(), response.body())
      .contains("application/json");
    return data(response);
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

package com.intavern.adventure;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.reference.ConfigurationKind;
import com.intavern.reference.ConfigurationLifecycle;
import com.intavern.reference.ReferenceDataService;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.UUID;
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
class AdventureLegacyIntegrationTest {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

  @LocalServerPort
  private int port;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @Autowired
  private ReferenceDataService referenceData;

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("intavern.test-console.enabled", () -> "true");
    registry.add("intavern.fixtures.enabled", () -> "true");
  }

  @Test
  void createsOneIdempotentSuccessorAndPreservesCompletedHistory() throws Exception {
    prepareConfiguration();
    String playerToken = login("user@example.com", "User123456!");
    CompletedAdventure predecessor = completedAdventure(playerToken, "Legacy One");
    String command = "legacy-create-" + UUID.randomUUID();
    String body = legacyBody(command, "Mira II");

    HttpResponse<String> first = post(
      "/api/v1/adventures/" + predecessor.adventureId() + "/legacy-successor",
      playerToken,
      body
    );
    HttpResponse<String> replay = post(
      "/api/v1/adventures/" + predecessor.adventureId() + "/legacy-successor",
      playerToken,
      body
    );

    assertThat(first.statusCode()).isEqualTo(200);
    assertThat(replay.statusCode()).isEqualTo(200);
    JsonNode successor = OBJECT_MAPPER.readTree(first.body()).at("/data");
    JsonNode replayed = OBJECT_MAPPER.readTree(replay.body()).at("/data");
    String successorId = successor.at("/adventureId").asText();
    assertThat(successorId).isNotBlank().isNotEqualTo(predecessor.adventureId());
    assertThat(successor.at("/character/characterId").asText()).isNotEqualTo(predecessor.characterId());
    assertThat(successor.at("/status").asText()).isEqualTo("DRAFT");
    assertThat(successor.at("/legacy/cycleNo").asInt()).isEqualTo(2);
    assertThat(successor.at("/legacy/predecessorAdventureId").asText()).isEqualTo(predecessor.adventureId());
    assertThat(successor.at("/character/attributes")).isEqualTo(
      OBJECT_MAPPER.readTree("{\"insight\":3,\"resolve\":4,\"vitality\":4}")
    );
    assertThat(successor.at("/character/talentIds/0").asText()).isEqualTo("legacy-wayfinder");
    assertThat(successor.at("/legacy/inheritedTalentUnlocks/0").asText())
      .isEqualTo("legacy-wayfinder");
    assertThat(replayed.at("/adventureId").asText()).isEqualTo(successorId);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AdventureLegacy\" WHERE \"predecessorAdventureId\" = ?",
      Integer.class,
      predecessor.adventureId()
    )).isEqualTo(1);

    assertPredecessorUnchanged(predecessor);
    JsonNode predecessorDetail = data(get(
      "/api/v1/adventures/" + predecessor.adventureId(), playerToken
    ));
    assertThat(predecessorDetail.at("/status").asText()).isEqualTo("COMPLETED");
    assertThat(predecessorDetail.at("/legacy/successorAdventureId").asText()).isEqualTo(successorId);
    assertThat(predecessorDetail.at("/legacy/newGamePlusAvailable").asBoolean()).isFalse();
    JsonNode successorDetail = data(get("/api/v1/adventures/" + successorId, playerToken));
    assertThat(successorDetail.at("/legacy/predecessorWorldName").asText()).isEqualTo("余烬边境");

    JsonNode listed = data(get("/api/v1/adventures", playerToken));
    JsonNode listedPredecessor = findAdventure(listed, predecessor.adventureId());
    JsonNode listedSuccessor = findAdventure(listed, successorId);
    assertThat(listedPredecessor.at("/legacy/successorAdventureId").asText()).isEqualTo(successorId);
    assertThat(listedSuccessor.at("/legacy/predecessorAdventureId").asText())
      .isEqualTo(predecessor.adventureId());
    assertThat(listedSuccessor.at("/legacy/cycleNo").asInt()).isEqualTo(2);

    assertThat(post(
      "/api/v1/adventures/" + predecessor.adventureId() + "/legacy-successor",
      playerToken,
      legacyBody(command, "Changed Name")
    ).statusCode()).isEqualTo(409);
    assertThat(post(
      "/api/v1/adventures/" + predecessor.adventureId() + "/legacy-successor",
      playerToken,
      legacyBody("another-" + UUID.randomUUID(), "Mira III")
    ).statusCode()).isEqualTo(409);
  }

  @Test
  void rejectsNonOwnedNonCompletedAndSafetyBlockedPredecessors() throws Exception {
    prepareConfiguration();
    String playerToken = login("user@example.com", "User123456!");
    CompletedAdventure predecessor = completedAdventure(playerToken, "Guarded Legacy");
    String otherToken = registerSecondPlayer();

    assertThat(post(
      "/api/v1/adventures/" + predecessor.adventureId() + "/legacy-successor",
      otherToken,
      legacyBody("not-owned-" + UUID.randomUUID(), "Intruder")
    ).statusCode()).isEqualTo(404);

    String draftId = createDraft(playerToken, "Still Draft");
    assertThat(post(
      "/api/v1/adventures/" + draftId + "/legacy-successor",
      playerToken,
      legacyBody("not-complete-" + UUID.randomUUID(), "Too Soon")
    ).statusCode()).isEqualTo(409);

    String adminToken = login("admin@example.com", "Admin123456!");
    try {
      assertThat(post(
        "/api/v1/admin/world-governance/revisions/world-emberfall-r2/safety/block",
        adminToken,
        "{\"expectedEventNo\":0,\"reasonCode\":\"TEST_BLOCK\",\"reason\":\"Legacy safety test\",\"evidence\":[]}"
      ).statusCode()).isEqualTo(200);
      JsonNode blockedDetail = data(get(
        "/api/v1/adventures/" + predecessor.adventureId(), playerToken
      ));
      assertThat(blockedDetail.at("/legacy/newGamePlusAvailable").asBoolean()).isFalse();
      HttpResponse<String> blocked = post(
        "/api/v1/adventures/" + predecessor.adventureId() + "/legacy-successor",
        playerToken,
        legacyBody("blocked-" + UUID.randomUUID(), "Blocked")
      );
      assertThat(blocked.statusCode()).isEqualTo(503);
      assertThat(OBJECT_MAPPER.readTree(blocked.body()).at("/code").asText())
        .isEqualTo("CAPABILITY_UNAVAILABLE");
    } finally {
      post(
        "/api/v1/admin/world-governance/revisions/world-emberfall-r2/safety/clear",
        adminToken,
        "{\"expectedEventNo\":1,\"reasonCode\":\"TEST_CLEAR\",\"reason\":\"Legacy safety test complete\",\"evidence\":[]}"
      );
    }
    assertPredecessorUnchanged(predecessor);
  }

  @Test
  void keepsSuccessorDraftRecoverableAfterOpeningFailure() throws Exception {
    prepareConfiguration();
    String playerToken = login("user@example.com", "User123456!");
    String adminToken = login("admin@example.com", "Admin123456!");
    CompletedAdventure predecessor = completedAdventure(playerToken, "Recoverable Legacy");
    JsonNode successor = data(post(
      "/api/v1/adventures/" + predecessor.adventureId() + "/legacy-successor",
      playerToken,
      legacyBody("recover-legacy-" + UUID.randomUUID(), "Recovery Child")
    ));
    String successorId = successor.at("/adventureId").asText();

    activateScenario(adminToken, "fake-llm-failure");
    JsonNode failed = data(post(
      "/api/v1/adventures/" + successorId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"failed-opening-" + UUID.randomUUID() + "\",\"expectedVersion\":0}"
    ));
    assertThat(failed.at("/status").asText()).isEqualTo("FAILED");
    assertThat(failed.at("/adventure/status").asText()).isEqualTo("DRAFT");
    assertThat(failed.at("/adventure/turns").isEmpty()).isTrue();

    activateScenario(adminToken, "fake-llm-success");
    JsonNode recovered = data(post(
      "/api/v1/adventures/" + successorId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"recovered-opening-" + UUID.randomUUID() + "\",\"expectedVersion\":0}"
    ));
    assertThat(recovered.at("/status").asText()).isEqualTo("SUCCEEDED");
    assertThat(recovered.at("/adventure/status").asText()).isEqualTo("ACTIVE");
    assertThat(recovered.at("/adventure/turns").size()).isEqualTo(1);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AdventureLegacy\" WHERE \"successorAdventureId\" = ?",
      Integer.class,
      successorId
    )).isEqualTo(1);
    assertPredecessorUnchanged(predecessor);
  }

  private void prepareConfiguration() throws Exception {
    try (var input = new ClassPathResource("reference/worlds/emberfall-v2.json").getInputStream()) {
      referenceData.importOfficialWorld(OBJECT_MAPPER.readTree(input));
    }
    activate(ConfigurationKind.WORLD_REVISION, "world-emberfall-r2");
    activate(ConfigurationKind.MODEL_PROFILE_REVISION, "model-profile-standard-local-r1");
    activate(ConfigurationKind.GENERATION_POLICY_RELEASE, "generation-policy-baseline-r1");
    activate(ConfigurationKind.QUOTA_PLAN_REVISION, "quota-free-r1");
  }

  private void activate(ConfigurationKind kind, String id) {
    var revision = referenceData.listRevisions().stream()
      .filter(candidate -> candidate.id().equals(id))
      .findFirst()
      .orElseThrow();
    if (revision.lifecycle() == ConfigurationLifecycle.DRAFT) {
      revision = referenceData.validate(kind, id, "user-admin", "legacy-test-validate-" + id);
    }
    if (revision.lifecycle() != ConfigurationLifecycle.ACTIVE) {
      referenceData.activate(kind, id, "user-admin", "legacy-test-activate-" + id);
    }
  }

  private CompletedAdventure completedAdventure(String token, String name) throws Exception {
    String adventureId = createDraft(token, name);
    String characterId = jdbcTemplate.queryForObject(
      "SELECT \"characterId\" FROM \"GameSession\" WHERE \"id\" = ?",
      String.class,
      adventureId
    );
    String story = "Immutable ending for " + name;
    jdbcTemplate.update("""
      INSERT INTO "GameTurn" (
        "id", "sessionId", "turnNo", "userActionType", "storyText", "randomEventJson",
        "scoreChangesJson", "optionsJson", "attributesBeforeJson", "attributesAfterJson",
        "requestTraceId", "promptVersion", "ruleVersion", "ruleFactsJson", "createdAt"
      ) VALUES (?, ?, 1, 'OPENING', ?, '{}'::jsonb, '{}'::jsonb, '[]'::jsonb,
        '{"insight":3,"resolve":3,"vitality":3}'::jsonb,
        '{"insight":6,"resolve":7,"vitality":10}'::jsonb,
        'legacy-fixture', 'generation-policy-baseline-r1', 'world-emberfall-r2',
        '{"endingType":"WANDERER"}'::jsonb, CURRENT_TIMESTAMP)
      """, UUID.randomUUID().toString(), adventureId, story);
    jdbcTemplate.update("""
      UPDATE "GameSession"
      SET "status" = 'FINISHED', "version" = 1, "roundCount" = 1,
        "currentAttributesJson" = '{"insight":6,"resolve":7,"vitality":10}'::jsonb,
        "snapshotJson" = jsonb_build_object(
          'narrative', ?, 'choices', '[]'::jsonb,
          'attributes', '{"insight":6,"resolve":7,"vitality":10}'::jsonb
        ),
        "endedAt" = CURRENT_TIMESTAMP, "updatedAt" = CURRENT_TIMESTAMP
      WHERE "id" = ?
      """, story, adventureId);
    return new CompletedAdventure(adventureId, characterId, story);
  }

  private String createDraft(String token, String name) throws Exception {
    JsonNode created = data(post(
      "/api/v1/adventures",
      token,
      """
        {
          "worldRevisionId":"world-emberfall-r2",
          "modelProfileCode":"STANDARD_LOCAL",
          "character":{
            "name":"%s","className":"Wayfarer","bio":"Legacy fixture",
            "attributes":{"insight":3,"resolve":3,"vitality":3},"talentIds":[]
          }
        }
        """.formatted(name)
    ));
    return created.at("/adventureId").asText();
  }

  private String legacyBody(String commandId, String name) {
    return """
      {
        "commandId":"%s",
        "worldRevisionId":"world-emberfall-r2",
        "modelProfileCode":"STANDARD_LOCAL",
        "character":{"name":"%s","className":"Wayfarer","bio":"A new identity"}
      }
      """.formatted(commandId, name);
  }

  private void assertPredecessorUnchanged(CompletedAdventure predecessor) {
    assertThat(jdbcTemplate.queryForMap("""
      SELECT "status"::text AS status, "version", "roundCount", "currentAttributesJson"::text AS attributes
      FROM "GameSession" WHERE "id" = ?
      """, predecessor.adventureId()))
      .containsEntry("status", "FINISHED")
      .containsEntry("version", 1)
      .containsEntry("roundCount", 1);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"storyText\" FROM \"GameTurn\" WHERE \"sessionId\" = ? AND \"turnNo\" = 1",
      String.class,
      predecessor.adventureId()
    )).isEqualTo(predecessor.story());
  }

  private String registerSecondPlayer() throws Exception {
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    String email = "legacy-other-" + suffix + "@example.com";
    String password = "Other123456!";
    assertThat(post(
      "/api/v1/auth/register",
      null,
      "{\"email\":\"" + email + "\",\"password\":\"" + password + "\",\"nickname\":\"other\"}"
    ).statusCode()).isEqualTo(200);
    String accountId = jdbcTemplate.queryForObject(
      "SELECT \"id\" FROM \"User\" WHERE \"email\" = ?",
      String.class,
      email
    );
    Timestamp now = Timestamp.from(java.time.Instant.now());
    jdbcTemplate.update(
      "UPDATE \"User\" SET \"status\" = 'ACTIVE', \"emailVerifiedAt\" = ? WHERE \"id\" = ?",
      now,
      accountId
    );
    jdbcTemplate.update("""
      INSERT INTO "UserRoleAssignment" ("id", "userId", "roleId", "assignmentSource", "assignedAt")
      VALUES (?, ?, 'role-user', 'SYSTEM', ?)
      """, UUID.randomUUID().toString(), accountId, now);
    jdbcTemplate.update("""
      INSERT INTO "QuotaPlanAssignment" (
        "id", "userId", "quotaPlanId", "assignmentSource", "effectiveFrom", "effectiveTo",
        "createdAt", "updatedAt", "quotaPlanRevisionId"
      ) VALUES (?, ?, 'quota-free', 'SYSTEM', ?, NULL, ?, ?, 'quota-free-r1')
      """, UUID.randomUUID().toString(), accountId, now, now, now);
    return login(email, password);
  }

  private void activateScenario(String adminToken, String code) throws Exception {
    assertThat(post(
      "/api/v1/admin/test-console/scenarios/" + code,
      adminToken,
      "{\"scope\":\"user-normal\",\"ttlSeconds\":60}"
    ).statusCode()).isEqualTo(200);
  }

  private JsonNode data(HttpResponse<String> response) throws Exception {
    assertThat(response.statusCode()).isEqualTo(200);
    return OBJECT_MAPPER.readTree(response.body()).at("/data");
  }

  private JsonNode findAdventure(JsonNode adventures, String adventureId) {
    for (JsonNode adventure : adventures) {
      if (adventureId.equals(adventure.at("/adventureId").asText())) return adventure;
    }
    throw new AssertionError("Adventure not found in list response: " + adventureId);
  }

  private String login(String email, String password) throws Exception {
    return data(post(
      "/api/v1/auth/login",
      null,
      "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"
    )).at("/accessToken").asText();
  }

  private HttpResponse<String> get(String path, String token) throws Exception {
    return client().send(
      HttpRequest.newBuilder(uri(path)).header("Authorization", "Bearer " + token).GET().build(),
      HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
    );
  }

  private HttpResponse<String> post(String path, String token, String body) throws Exception {
    HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json");
    if (token != null) builder.header("Authorization", "Bearer " + token);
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

  private record CompletedAdventure(String adventureId, String characterId, String story) {
  }
}

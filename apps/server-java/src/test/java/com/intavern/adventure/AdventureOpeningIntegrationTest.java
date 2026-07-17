package com.intavern.adventure;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdventureOpeningIntegrationTest {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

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
  void createsACharacterAndDraftAdventureBeforeOpeningGeneration() throws Exception {
    publishInitialConfiguration();
    String playerToken = login("user@example.com", "User123456!");

    HttpResponse<String> created = post(
      "/api/v1/adventures",
      playerToken,
      """
        {
          "worldRevisionId":"world-emberfall-r1",
          "modelProfileCode":"STANDARD_LOCAL",
          "character":{
            "name":"Mira",
            "className":"Wayfarer",
            "bio":"A courier from the northern road.",
            "age":"24",
            "gender":"female",
            "personality":"curious",
            "origin":"Graylight",
            "attributes":{"insight":3,"resolve":4,"vitality":3},
            "talentIds":["ember-sense"]
          }
        }
        """
    );

    assertThat(created.statusCode()).isEqualTo(200);
    JsonNode adventure = OBJECT_MAPPER.readTree(created.body()).at("/data");
    assertThat(adventure.at("/status").asText()).isEqualTo("DRAFT");
    assertThat(adventure.at("/version").asInt()).isZero();
    assertThat(adventure.at("/worldRevisionId").asText()).isEqualTo("world-emberfall-r1");
    assertThat(adventure.at("/preferredModelProfileCode").asText()).isEqualTo("STANDARD_LOCAL");
    assertThat(adventure.at("/character/name").asText()).isEqualTo("Mira");
    String adventureId = adventure.at("/adventureId").asText();
    String characterId = adventure.at("/character/characterId").asText();
    assertThat(adventureId).isNotBlank();
    assertThat(characterId).isNotBlank();

    assertThat(jdbcTemplate.queryForMap("""
      SELECT "status"::text AS status, "version", "worldRevisionId", "preferredModelProfileId"
      FROM "GameSession" WHERE "id" = ?
      """, adventureId)).containsEntry("status", "DRAFT")
      .containsEntry("version", 0)
      .containsEntry("worldRevisionId", "world-emberfall-r1")
      .containsEntry("preferredModelProfileId", "model-profile-standard-local");
    assertThat(jdbcTemplate.queryForMap("""
      SELECT "userId", "worldRevisionId", "name", "className", "attributesJson"::text AS attributes
      FROM "Character" WHERE "id" = ?
      """, characterId)).containsEntry("userId", "user-normal")
      .containsEntry("worldRevisionId", "world-emberfall-r1")
      .containsEntry("name", "Mira")
      .containsEntry("className", "Wayfarer");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"GenerationAttempt\" WHERE \"adventureId\" = ?",
      Integer.class,
      adventureId
    )).isZero();
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"GameTurn\" WHERE \"sessionId\" = ?",
      Integer.class,
      adventureId
    )).isZero();
  }

  @Test
  void persistsAttemptAndReservationBeforeProviderThenCommitsOpeningAtomically() throws Exception {
    publishInitialConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    assertThat(post(
      "/api/v1/admin/test-console/scenarios/fake-llm-slow",
      adminToken,
      "{\"scope\":\"user-normal\",\"ttlSeconds\":60,\"parameters\":{\"delayMs\":\"1200\"}}"
    ).statusCode()).isEqualTo(200);
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Nara");

    CompletableFuture<HttpResponse<String>> opening = CompletableFuture.supplyAsync(() -> {
      try {
        return post(
          "/api/v1/adventures/" + adventureId + "/opening-attempts",
          playerToken,
          "{\"commandId\":\"opening-success-1\",\"expectedVersion\":0}"
        );
      } catch (Exception exception) {
        throw new CompletionException(exception);
      }
    });

    awaitDatabaseRow("SELECT COUNT(*) FROM \"GenerationAttempt\" WHERE \"adventureId\" = ?", adventureId);
    assertThat(opening.isDone()).isFalse();
    assertThat(jdbcTemplate.queryForMap("""
      SELECT "status", "modelProfileRevisionId", "generationPolicyReleaseId"
      FROM "GenerationAttempt" WHERE "adventureId" = ?
      """, adventureId)).containsEntry("status", "STARTED")
      .containsEntry("modelProfileRevisionId", "model-profile-standard-local-r1")
      .containsEntry("generationPolicyReleaseId", "generation-policy-baseline-r1");
    assertThat(jdbcTemplate.queryForMap("""
      SELECT "status", "quotaPlanRevisionId" FROM "QuotaReservation" WHERE "adventureId" = ?
      """, adventureId)).containsEntry("status", "RESERVED")
      .containsEntry("quotaPlanRevisionId", "quota-free-r1");
    assertThat(jdbcTemplate.queryForMap("""
      SELECT "status"::text AS status, "version" FROM "GameSession" WHERE "id" = ?
      """, adventureId)).containsEntry("status", "DRAFT").containsEntry("version", 0);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"GameTurn\" WHERE \"sessionId\" = ?",
      Integer.class,
      adventureId
    )).isZero();

    HttpResponse<String> completed = opening.join();
    assertThat(completed.statusCode()).isEqualTo(200);
    JsonNode result = OBJECT_MAPPER.readTree(completed.body()).at("/data");
    assertThat(result.at("/status").asText()).isEqualTo("SUCCEEDED");
    assertThat(result.at("/adventure/status").asText()).isEqualTo("ACTIVE");
    assertThat(result.at("/adventure/version").asInt()).isEqualTo(1);
    assertThat(result.at("/adventure/snapshot/narrative").asText())
      .isEqualTo("The lantern flares as the sealed letter opens.");
    assertThat(result.at("/adventure/snapshot/choices").size()).isEqualTo(2);
    assertThat(result.at("/adventure/turns").size()).isEqualTo(1);

    assertThat(jdbcTemplate.queryForMap("""
      SELECT "status"::text AS status, "version", "roundCount" FROM "GameSession" WHERE "id" = ?
      """, adventureId)).containsEntry("status", "ACTIVE")
      .containsEntry("version", 1)
      .containsEntry("roundCount", 1);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"GameTurn\" WHERE \"sessionId\" = ? AND \"userActionType\" = 'OPENING'",
      Integer.class,
      adventureId
    )).isEqualTo(1);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"status\" FROM \"QuotaReservation\" WHERE \"adventureId\" = ?",
      String.class,
      adventureId
    )).isEqualTo("SETTLED");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"QuotaUsage\" WHERE \"adventureId\" = ?",
      Integer.class,
      adventureId
    )).isEqualTo(1);
  }

  @Test
  void replayingASuccessfulOpeningCommandReturnsTheExistingResultWithoutAnotherTurn() throws Exception {
    publishInitialConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    assertThat(post(
      "/api/v1/admin/test-console/scenarios/fake-llm-success",
      adminToken,
      "{\"scope\":\"user-normal\",\"ttlSeconds\":60}"
    ).statusCode()).isEqualTo(200);
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Ilyra");
    String command = "{\"commandId\":\"opening-replay-1\",\"expectedVersion\":0}";

    HttpResponse<String> first = post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      command
    );
    HttpResponse<String> replay = post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      command
    );

    assertThat(first.statusCode()).isEqualTo(200);
    assertThat(replay.statusCode()).isEqualTo(200);
    JsonNode firstResult = OBJECT_MAPPER.readTree(first.body()).at("/data");
    JsonNode replayResult = OBJECT_MAPPER.readTree(replay.body()).at("/data");
    assertThat(replayResult.at("/attemptId").asText())
      .isEqualTo(firstResult.at("/attemptId").asText());
    assertThat(replayResult.at("/status").asText()).isEqualTo("SUCCEEDED");
    assertThat(replayResult.at("/adventure/turns").size()).isEqualTo(1);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"GenerationAttempt\" WHERE \"adventureId\" = ?",
      Integer.class,
      adventureId
    )).isEqualTo(1);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"GameTurn\" WHERE \"sessionId\" = ?",
      Integer.class,
      adventureId
    )).isEqualTo(1);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"QuotaUsage\" WHERE \"adventureId\" = ?",
      Integer.class,
      adventureId
    )).isEqualTo(1);
  }

  @Test
  void submitsOpaqueChoiceAndBoundedFreeTextWithVersionAndCommandIdempotency() throws Exception {
    publishInitialConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    activateScenario(adminToken, "fake-llm-success");
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Intent-Mira");
    JsonNode opening = OBJECT_MAPPER.readTree(post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"opening-intent-1\",\"expectedVersion\":0}"
    ).body()).at("/data/adventure");
    String choiceId = opening.at("/snapshot/choices/0/choiceId").asText();

    HttpResponse<String> invalidChoice = post(
      "/api/v1/adventures/" + adventureId + "/intents",
      playerToken,
      "{\"commandId\":\"invalid-choice-1\",\"expectedVersion\":1,\"choiceId\":\"not-issued\"}"
    );
    assertThat(invalidChoice.statusCode()).isEqualTo(400);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"GenerationAttempt\" WHERE \"adventureId\" = ?",
      Integer.class,
      adventureId
    )).isEqualTo(1);

    HttpResponse<String> whitespaceFreeText = post(
      "/api/v1/adventures/" + adventureId + "/intents",
      playerToken,
      "{\"commandId\":\"whitespace-free-text-1\",\"expectedVersion\":1,\"freeText\":\"   \"}"
    );
    assertThat(whitespaceFreeText.statusCode()).isEqualTo(400);
    HttpResponse<String> oversizedFreeText = post(
      "/api/v1/adventures/" + adventureId + "/intents",
      playerToken,
      "{\"commandId\":\"oversized-free-text-1\",\"expectedVersion\":1,\"freeText\":\""
        + "x".repeat(2001) + "\"}"
    );
    assertThat(oversizedFreeText.statusCode()).isEqualTo(400);

    HttpResponse<String> choice = post(
      "/api/v1/adventures/" + adventureId + "/intents",
      playerToken,
      "{\"commandId\":\"choice-intent-1\",\"expectedVersion\":1,\"choiceId\":\"" + choiceId + "\"}"
    );
    assertThat(choice.statusCode()).isEqualTo(200);
    JsonNode choiceResult = OBJECT_MAPPER.readTree(choice.body()).at("/data");
    assertThat(choiceResult.at("/status").asText()).isEqualTo("SUCCEEDED");
    assertThat(choiceResult.at("/adventure/version").asInt()).isEqualTo(2);
    assertThat(choiceResult.at("/adventure/turns/1/actionType").asText()).isEqualTo("OPTION");

    HttpResponse<String> replay = post(
      "/api/v1/adventures/" + adventureId + "/intents",
      playerToken,
      "{\"commandId\":\"choice-intent-1\",\"expectedVersion\":1,\"choiceId\":\"" + choiceId + "\"}"
    );
    assertThat(replay.statusCode()).isEqualTo(200);
    assertThat(OBJECT_MAPPER.readTree(replay.body()).at("/data/adventure/turns").size()).isEqualTo(2);

    HttpResponse<String> stale = post(
      "/api/v1/adventures/" + adventureId + "/intents",
      playerToken,
      "{\"commandId\":\"stale-intent-1\",\"expectedVersion\":1,\"freeText\":\"继续观察\"}"
    );
    assertThat(stale.statusCode()).isEqualTo(409);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"GenerationAttempt\" WHERE \"adventureId\" = ?",
      Integer.class,
      adventureId
    )).isEqualTo(2);

    HttpResponse<String> freeText = post(
      "/api/v1/adventures/" + adventureId + "/intents",
      playerToken,
      "{\"commandId\":\"free-text-intent-1\",\"expectedVersion\":2,\"freeText\":\"继续观察\"}"
    );
    assertThat(freeText.statusCode()).isEqualTo(200);
    JsonNode freeTextResult = OBJECT_MAPPER.readTree(freeText.body()).at("/data");
    assertThat(freeTextResult.at("/adventure/version").asInt()).isEqualTo(3);
    assertThat(freeTextResult.at("/adventure/turns/2/actionType").asText()).isEqualTo("FREE_TEXT");
  }

  @Test
  void commitsServerOwnedNormalEventAndEndingTurnsThenRejectsFurtherIntent() throws Exception {
    publishInitialConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    activateScenario(adminToken, "fake-llm-success");
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Rule-Mira");
    JsonNode adventure = OBJECT_MAPPER.readTree(post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"opening-rules-1\",\"expectedVersion\":0}"
    ).body()).at("/data/adventure");

    adventure = submitCurrentChoice(playerToken, adventureId, adventure, "rules-turn-2");
    JsonNode normalTurn = adventure.at("/turns/1");
    assertThat(normalTurn.at("/turnNo").asInt()).isEqualTo(2);
    assertThat(normalTurn.at("/eventCode").asText("")).isEmpty();
    assertThat(normalTurn.at("/attributeChanges/resolve").asInt()).isEqualTo(1);
    assertThat(normalTurn.at("/generationPolicyReleaseId").asText())
      .isEqualTo("generation-policy-baseline-r1");
    assertThat(normalTurn.at("/ruleVersion").asText()).isEqualTo("world-emberfall-r1");

    adventure = submitCurrentChoice(playerToken, adventureId, adventure, "rules-turn-3");
    JsonNode eventTurn = adventure.at("/turns/2");
    assertThat(eventTurn.at("/turnNo").asInt()).isEqualTo(3);
    assertThat(eventTurn.at("/eventCode").asText()).isIn("EMBER_WIND", "GUIDING_EMBER");
    assertThat(eventTurn.at("/eventDescription").asText()).isNotBlank();
    assertThat(eventTurn.at("/ruleVersion").asText()).isEqualTo("world-emberfall-r1");
    assertThat(jdbcTemplate.queryForMap("""
      SELECT "promptVersion", "ruleVersion", "rawLlmResponseJson"::text AS proposal,
        "ruleFactsJson"::text AS facts
      FROM "GameTurn" WHERE "sessionId" = ? AND "turnNo" = 3
      """, adventureId))
      .containsEntry("promptVersion", "generation-policy-baseline-r1")
      .containsEntry("ruleVersion", "world-emberfall-r1");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"ruleFactsJson\" ->> 'proposalValidationOutcome' FROM \"GameTurn\" WHERE \"sessionId\" = ? AND \"turnNo\" = 3",
      String.class,
      adventureId
    )).isEqualTo("ACCEPTED");

    while (!"COMPLETED".equals(adventure.at("/status").asText())) {
      int nextVersion = adventure.at("/version").asInt() + 1;
      adventure = submitCurrentChoice(
        playerToken,
        adventureId,
        adventure,
        "rules-turn-" + nextVersion
      );
    }

    assertThat(adventure.at("/version").asInt()).isEqualTo(7);
    assertThat(adventure.at("/snapshot/choices").isEmpty()).isTrue();
    assertThat(adventure.at("/snapshot/attributes/resolve").asInt()).isEqualTo(10);
    JsonNode endingTurn = adventure.at("/turns/6");
    assertThat(endingTurn.at("/endingType").asText()).isEqualTo("WARDEN");

    JsonNode reloaded = OBJECT_MAPPER.readTree(get(
      "/api/v1/adventures/" + adventureId,
      playerToken
    ).body()).at("/data");
    assertThat(reloaded.at("/status").asText()).isEqualTo("COMPLETED");
    assertThat(reloaded.at("/turns/2/eventCode").asText()).isEqualTo(eventTurn.at("/eventCode").asText());
    assertThat(reloaded.at("/turns/6/endingType").asText()).isEqualTo("WARDEN");

    int attemptsBeforeRejectedIntent = jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"GenerationAttempt\" WHERE \"adventureId\" = ?",
      Integer.class,
      adventureId
    );
    HttpResponse<String> rejected = post(
      "/api/v1/adventures/" + adventureId + "/intents",
      playerToken,
      "{\"commandId\":\"after-ending-1\",\"expectedVersion\":7,\"freeText\":\"继续\"}"
    );
    assertThat(rejected.statusCode()).isEqualTo(409);
    assertThat(OBJECT_MAPPER.readTree(rejected.body()).at("/data/status").asText()).isEqualTo("COMPLETED");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"GenerationAttempt\" WHERE \"adventureId\" = ?",
      Integer.class,
      adventureId
    )).isEqualTo(attemptsBeforeRejectedIntent);
  }

  @Test
  void rejectsSecondTabWhileAnIntentAttemptIsActiveAndReturnsCurrentVersion() throws Exception {
    publishInitialConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    activateScenario(adminToken, "fake-llm-success");
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Concurrent-Mira");
    JsonNode opening = OBJECT_MAPPER.readTree(post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"opening-concurrent-1\",\"expectedVersion\":0}"
    ).body()).at("/data/adventure");
    String choiceId = opening.at("/snapshot/choices/0/choiceId").asText();

    activateScenario(adminToken, "fake-llm-slow");
    CompletableFuture<HttpResponse<String>> first = CompletableFuture.supplyAsync(() -> {
      try {
        return post(
          "/api/v1/adventures/" + adventureId + "/intents",
          playerToken,
          "{\"commandId\":\"concurrent-intent-1\",\"expectedVersion\":1,\"choiceId\":\"" + choiceId + "\"}"
        );
      } catch (Exception exception) {
        throw new CompletionException(exception);
      }
    });
    awaitDatabaseRow(
      "SELECT COUNT(*) FROM \"GenerationAttempt\" WHERE \"adventureId\" = ? AND \"status\" = 'STARTED'",
      adventureId
    );

    HttpResponse<String> second = post(
      "/api/v1/adventures/" + adventureId + "/intents",
      playerToken,
      "{\"commandId\":\"concurrent-intent-2\",\"expectedVersion\":1,\"freeText\":\"继续观察\"}"
    );
    assertThat(second.statusCode()).isEqualTo(409);
    JsonNode conflict = OBJECT_MAPPER.readTree(second.body()).at("/data");
    assertThat(conflict.at("/adventureId").asText()).isEqualTo(adventureId);
    assertThat(conflict.at("/status").asText()).isEqualTo("ACTIVE");
    assertThat(conflict.at("/currentVersion").asInt()).isEqualTo(1);
    assertThat(conflict.at("/activeAttemptId").asText()).isNotBlank();

    HttpResponse<String> completed = first.join();
    assertThat(completed.statusCode()).isEqualTo(200);
    JsonNode completedAdventure = OBJECT_MAPPER.readTree(completed.body()).at("/data/adventure");
    assertThat(completedAdventure.at("/version").asInt()).isEqualTo(2);
    assertThat(completedAdventure.at("/turns").size()).isEqualTo(2);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"GenerationAttempt\" WHERE \"adventureId\" = ? AND \"status\" = 'STARTED'",
      Integer.class,
      adventureId
    )).isZero();
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"GameTurn\" WHERE \"sessionId\" = ?",
      Integer.class,
      adventureId
    )).isEqualTo(2);
  }

  @Test
  void concurrentDuplicateDeliverySharesOneAttemptAndOneTurn() throws Exception {
    publishInitialConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    activateScenario(adminToken, "fake-llm-success");
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Duplicate-Mira");
    JsonNode opening = OBJECT_MAPPER.readTree(post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"opening-duplicate-1\",\"expectedVersion\":0}"
    ).body()).at("/data/adventure");
    String choiceId = opening.at("/snapshot/choices/0/choiceId").asText();

    activateScenario(adminToken, "fake-llm-slow");
    String command = "{\"commandId\":\"duplicate-intent-1\",\"expectedVersion\":1,\"choiceId\":\"" + choiceId + "\"}";
    CompletableFuture<HttpResponse<String>> first = CompletableFuture.supplyAsync(() -> {
      try {
        return post("/api/v1/adventures/" + adventureId + "/intents", playerToken, command);
      } catch (Exception exception) {
        throw new CompletionException(exception);
      }
    });
    awaitDatabaseRow(
      "SELECT COUNT(*) FROM \"GenerationAttempt\" WHERE \"adventureId\" = ? AND \"status\" = 'STARTED'",
      adventureId
    );

    HttpResponse<String> duplicate = post("/api/v1/adventures/" + adventureId + "/intents", playerToken, command);
    assertThat(duplicate.statusCode()).isEqualTo(200);
    JsonNode duplicateResult = OBJECT_MAPPER.readTree(duplicate.body()).at("/data");
    assertThat(duplicateResult.at("/status").asText()).isEqualTo("STARTED");

    HttpResponse<String> completed = first.join();
    JsonNode completedResult = OBJECT_MAPPER.readTree(completed.body()).at("/data");
    assertThat(completedResult.at("/status").asText()).isEqualTo("SUCCEEDED");
    assertThat(OBJECT_MAPPER.readTree(post(
      "/api/v1/adventures/" + adventureId + "/intents", playerToken, command
    ).body()).at("/data/status").asText()).isEqualTo("SUCCEEDED");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"GenerationAttempt\" WHERE \"adventureId\" = ?",
      Integer.class,
      adventureId
    )).isEqualTo(2);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"GameTurn\" WHERE \"sessionId\" = ?",
      Integer.class,
      adventureId
    )).isEqualTo(2);
  }

  @Test
  void failedIntentReleasesQuotaAndLeavesThePreviousSnapshotUntouched() throws Exception {
    publishInitialConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    activateScenario(adminToken, "fake-llm-success");
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Failed-Intent");
    JsonNode opening = OBJECT_MAPPER.readTree(post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"opening-failed-intent-1\",\"expectedVersion\":0}"
    ).body()).at("/data/adventure");
    String choiceId = opening.at("/snapshot/choices/0/choiceId").asText();

    activateScenario(adminToken, "fake-llm-failure");
    HttpResponse<String> failed = post(
      "/api/v1/adventures/" + adventureId + "/intents",
      playerToken,
      "{\"commandId\":\"failed-intent-1\",\"expectedVersion\":1,\"choiceId\":\"" + choiceId + "\"}"
    );
    assertThat(failed.statusCode()).isEqualTo(200);
    JsonNode result = OBJECT_MAPPER.readTree(failed.body()).at("/data");
    assertThat(result.at("/status").asText()).isEqualTo("FAILED");
    assertThat(result.at("/adventure/version").asInt()).isEqualTo(1);
    assertThat(result.at("/adventure/turns").size()).isEqualTo(1);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"GameTurn\" WHERE \"sessionId\" = ?",
      Integer.class,
      adventureId
    )).isEqualTo(1);
    assertThat(jdbcTemplate.queryForList(
      "SELECT \"status\" FROM \"QuotaReservation\" WHERE \"adventureId\" = ? ORDER BY \"createdAt\"",
      String.class,
      adventureId
    )).containsExactly("SETTLED", "RELEASED");
  }

  @Test
  void emptyOpeningProposalReleasesReservationAndKeepsTheAdventureDraft() throws Exception {
    publishInitialConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    assertThat(post(
      "/api/v1/admin/test-console/scenarios/fake-llm-empty",
      adminToken,
      "{\"scope\":\"user-normal\",\"ttlSeconds\":60}"
    ).statusCode()).isEqualTo(200);
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Tamsin");

    HttpResponse<String> response = post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"opening-empty-1\",\"expectedVersion\":0}"
    );

    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode result = OBJECT_MAPPER.readTree(response.body()).at("/data");
    assertThat(result.at("/status").asText()).isEqualTo("INVALID_OUTPUT");
    assertThat(result.at("/failureCode").asText()).isEqualTo("NARRATIVE_PROPOSAL_INVALID");
    assertThat(result.at("/adventure/status").asText()).isEqualTo("DRAFT");
    assertThat(result.at("/adventure/version").asInt()).isZero();
    assertThat(result.at("/adventure/turns").isEmpty()).isTrue();
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"status\" FROM \"QuotaReservation\" WHERE \"adventureId\" = ?",
      String.class,
      adventureId
    )).isEqualTo("RELEASED");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"QuotaUsage\" WHERE \"adventureId\" = ?",
      Integer.class,
      adventureId
    )).isZero();
  }

  @Test
  void malformedOpeningProposalReleasesReservationAndKeepsTheAdventureDraft() throws Exception {
    publishInitialConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    activateScenario(adminToken, "fake-llm-malformed");
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Tamsin-Malformed");

    HttpResponse<String> response = post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"opening-malformed-1\",\"expectedVersion\":0}"
    );

    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode result = OBJECT_MAPPER.readTree(response.body()).at("/data");
    assertThat(result.at("/status").asText()).isEqualTo("INVALID_OUTPUT");
    assertThat(result.at("/failureCode").asText()).isEqualTo("NARRATIVE_PROPOSAL_INVALID");
    assertThat(result.at("/adventure/status").asText()).isEqualTo("DRAFT");
    assertThat(result.at("/adventure/turns").isEmpty()).isTrue();
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"providerRequestCount\" FROM \"GenerationAttempt\" WHERE \"id\" = ?",
      Integer.class,
      result.at("/attemptId").asText()
    )).isEqualTo(2);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"status\" FROM \"QuotaReservation\" WHERE \"adventureId\" = ?",
      String.class,
      adventureId
    )).isEqualTo("RELEASED");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"QuotaUsage\" WHERE \"adventureId\" = ?",
      Integer.class,
      adventureId
    )).isZero();
  }

  @Test
  void reloadsTheCommittedAdventureAndHidesItFromOtherAccounts() throws Exception {
    publishInitialConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    assertThat(post(
      "/api/v1/admin/test-console/scenarios/fake-llm-success",
      adminToken,
      "{\"scope\":\"user-normal\",\"ttlSeconds\":60}"
    ).statusCode()).isEqualTo(200);
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Seren");
    assertThat(post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"opening-reload-1\",\"expectedVersion\":0}"
    ).statusCode()).isEqualTo(200);

    HttpResponse<String> reloaded = get("/api/v1/adventures/" + adventureId, playerToken);
    HttpResponse<String> hidden = get("/api/v1/adventures/" + adventureId, adminToken);

    assertThat(reloaded.statusCode()).isEqualTo(200);
    JsonNode adventure = OBJECT_MAPPER.readTree(reloaded.body()).at("/data");
    assertThat(adventure.at("/adventureId").asText()).isEqualTo(adventureId);
    assertThat(adventure.at("/status").asText()).isEqualTo("ACTIVE");
    assertThat(adventure.at("/version").asInt()).isEqualTo(1);
    assertThat(adventure.at("/snapshot/narrative").asText())
      .isEqualTo("The lantern flares as the sealed letter opens.");
    assertThat(adventure.at("/turns").size()).isEqualTo(1);
    assertThat(hidden.statusCode()).isEqualTo(404);
  }

  @Test
  void listsOwnedDraftAndActiveAdventuresForRecovery() throws Exception {
    publishInitialConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    assertThat(post(
      "/api/v1/admin/test-console/scenarios/fake-llm-success",
      adminToken,
      "{\"scope\":\"user-normal\",\"ttlSeconds\":60}"
    ).statusCode()).isEqualTo(200);
    String playerToken = login("user@example.com", "User123456!");
    String draftId = createDraft(playerToken, "Elowen");
    String activeId = createDraft(playerToken, "Kael");
    assertThat(post(
      "/api/v1/adventures/" + activeId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"opening-list-1\",\"expectedVersion\":0}"
    ).statusCode()).isEqualTo(200);

    HttpResponse<String> response = get("/api/v1/adventures", playerToken);

    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode adventures = OBJECT_MAPPER.readTree(response.body()).at("/data");
    assertThat(adventures.isArray()).isTrue();
    assertThat(findAdventure(adventures, draftId).at("/status").asText()).isEqualTo("DRAFT");
    assertThat(findAdventure(adventures, activeId).at("/status").asText()).isEqualTo("ACTIVE");
  }

  @Test
  void retriesAFailedOpeningWithANewCommandWithoutChargingTheFailure() throws Exception {
    publishInitialConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    activateScenario(adminToken, "fake-llm-failure");
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Maelin");

    HttpResponse<String> failed = post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"opening-retry-failed\",\"expectedVersion\":0}"
    );

    assertThat(failed.statusCode()).isEqualTo(200);
    JsonNode failedResult = OBJECT_MAPPER.readTree(failed.body()).at("/data");
    assertThat(failedResult.at("/status").asText()).isEqualTo("FAILED");
    assertThat(failedResult.at("/failureCode").asText()).isEqualTo("MODEL_FAILURE");
    assertThat(failedResult.at("/adventure/status").asText()).isEqualTo("DRAFT");
    assertThat(failedResult.at("/adventure/turns").isEmpty()).isTrue();

    activateScenario(adminToken, "fake-llm-success");
    HttpResponse<String> retried = post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"opening-retry-success\",\"expectedVersion\":0}"
    );

    assertThat(retried.statusCode()).isEqualTo(200);
    JsonNode retryResult = OBJECT_MAPPER.readTree(retried.body()).at("/data");
    assertThat(retryResult.at("/status").asText()).isEqualTo("SUCCEEDED");
    assertThat(retryResult.at("/adventure/status").asText()).isEqualTo("ACTIVE");
    assertThat(retryResult.at("/adventure/turns").size()).isEqualTo(1);
    assertThat(jdbcTemplate.queryForList(
      "SELECT \"status\" FROM \"QuotaReservation\" WHERE \"adventureId\" = ? ORDER BY \"createdAt\"",
      String.class,
      adventureId
    )).containsExactly("RELEASED", "SETTLED");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"GenerationAttempt\" WHERE \"adventureId\" = ?",
      Integer.class,
      adventureId
    )).isEqualTo(2);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"QuotaUsage\" WHERE \"adventureId\" = ?",
      Integer.class,
      adventureId
    )).isEqualTo(1);
  }

  @Test
  void timesOutOpeningWithoutCreatingATurnOrUsage() throws Exception {
    publishInitialConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    activateScenario(adminToken, "fake-llm-timeout");
    String playerToken = login("user@example.com", "User123456!");
    String adventureId = createDraft(playerToken, "Orin");

    HttpResponse<String> response = post(
      "/api/v1/adventures/" + adventureId + "/opening-attempts",
      playerToken,
      "{\"commandId\":\"opening-timeout-1\",\"expectedVersion\":0}"
    );

    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode result = OBJECT_MAPPER.readTree(response.body()).at("/data");
    assertThat(result.at("/status").asText()).isEqualTo("TIMED_OUT");
    assertThat(result.at("/failureCode").asText()).isEqualTo("MODEL_TIMEOUT");
    assertThat(result.at("/adventure/status").asText()).isEqualTo("DRAFT");
    assertThat(result.at("/adventure/turns").isEmpty()).isTrue();
    assertThat(jdbcTemplate.queryForObject(
      "SELECT \"status\" FROM \"QuotaReservation\" WHERE \"adventureId\" = ?",
      String.class,
      adventureId
    )).isEqualTo("RELEASED");
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"QuotaUsage\" WHERE \"adventureId\" = ?",
      Integer.class,
      adventureId
    )).isZero();
  }

  @Test
  void listsOnlyPlayableWorldAndModelProfileCombinations() throws Exception {
    publishInitialConfiguration();
    String playerToken = login("user@example.com", "User123456!");

    HttpResponse<String> response = get("/api/v1/adventures/options", playerToken);

    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode options = OBJECT_MAPPER.readTree(response.body()).at("/data");
    assertThat(options.isArray()).isTrue();
    JsonNode emberfall = findOption(options, "world-emberfall-r1");
    assertThat(emberfall.at("/worldCode").asText()).isEqualTo("EMBERFALL");
    assertThat(emberfall.at("/worldName").asText()).isEqualTo("余烬边境");
    assertThat(emberfall.at("/modelProfiles").size()).isEqualTo(1);
    assertThat(emberfall.at("/modelProfiles/0/code").asText()).isEqualTo("STANDARD_LOCAL");
    assertThat(emberfall.at("/modelProfiles/0/name").asText()).isEqualTo("标准本地模型");
    assertThat(emberfall.at("/modelProfiles/0/capabilityTier").asText()).isEqualTo("STANDARD");
  }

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
            "talentIds":["ember-sense"]
          }
        }
        """.formatted(characterName)
    );
    assertThat(created.statusCode()).isEqualTo(200);
    return OBJECT_MAPPER.readTree(created.body()).at("/data/adventureId").asText();
  }

  private JsonNode submitCurrentChoice(
    String playerToken,
    String adventureId,
    JsonNode adventure,
    String commandId
  ) throws Exception {
    int expectedVersion = adventure.at("/version").asInt();
    String choiceId = adventure.at("/snapshot/choices/0/choiceId").asText();
    HttpResponse<String> response = post(
      "/api/v1/adventures/" + adventureId + "/intents",
      playerToken,
      "{\"commandId\":\"" + commandId + "\",\"expectedVersion\":" + expectedVersion
        + ",\"choiceId\":\"" + choiceId + "\"}"
    );
    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode result = OBJECT_MAPPER.readTree(response.body()).at("/data");
    assertThat(result.at("/status").asText()).isEqualTo("SUCCEEDED");
    return result.at("/adventure");
  }

  private JsonNode findAdventure(JsonNode adventures, String adventureId) {
    for (JsonNode adventure : adventures) {
      if (adventureId.equals(adventure.path("adventureId").asText())) {
        return adventure;
      }
    }
    throw new AssertionError("Missing Adventure " + adventureId);
  }

  private JsonNode findOption(JsonNode options, String worldRevisionId) {
    for (JsonNode option : options) {
      if (worldRevisionId.equals(option.path("worldRevisionId").asText())) {
        return option;
      }
    }
    throw new AssertionError("Missing playable World Revision " + worldRevisionId);
  }

  private void awaitDatabaseRow(String sql, String id) throws InterruptedException {
    long deadline = System.nanoTime() + Duration.ofSeconds(3).toNanos();
    while (System.nanoTime() < deadline) {
      Integer count = jdbcTemplate.queryForObject(sql, Integer.class, id);
      if (count != null && count > 0) {
        return;
      }
      Thread.sleep(20);
    }
    throw new AssertionError("Timed out waiting for persisted generation state");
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

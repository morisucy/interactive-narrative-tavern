package com.intavern.adventure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.intavern.adventure.dto.CreateAdventureRequest;
import com.intavern.adventure.dto.CreateCharacterRequest;
import com.intavern.adventure.dto.StartOpeningRequest;
import com.intavern.adventure.dto.SubmitIntentRequest;
import com.intavern.adventure.persistence.AdventureInsert;
import com.intavern.adventure.persistence.AdventureMapper;
import com.intavern.adventure.persistence.AdventureReferenceSelectionRecord;
import com.intavern.adventure.persistence.AdventureRow;
import com.intavern.adventure.persistence.OpeningReferenceRecord;
import com.intavern.adventure.persistence.ProviderRequestContext;
import com.intavern.auth.model.AuthPayloads.AccountPayload;
import com.intavern.auth.model.AuthPayloads.CapabilitiesPayload;
import com.intavern.auth.model.AuthPayloads.ProfilePayload;
import com.intavern.auth.model.AuthPayloads.QuotaPayload;
import com.intavern.auth.model.AuthPayloads.SessionPayload;
import com.intavern.generation.GenerationProviderOverrideResolver;
import com.intavern.generation.GenerationProviderOverrideResolver.ResolvedProviderPrompt;
import com.intavern.generation.GenerationPolicyRules;
import com.intavern.generation.NoOpGenerationProviderOverrideResolver;
import com.intavern.quota.QuotaService;
import com.intavern.security.AuthenticatedPrincipal;
import com.intavern.world.WorldGenerationAttemptStarter;
import com.intavern.world.persistence.EligibleWorldModelRecord;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class GenerationTransactionServiceTest {

  private final AdventureMapper mapper = mock(AdventureMapper.class);
  private final GenerationTransactionService service = new GenerationTransactionService(
    mapper, new ObjectMapper(), Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)
  );

  @Test
  void readsThePinnedIntegerProviderRequestLimit() {
    when(mapper.findGenerationPolicyRulesForAttempt("attempt-1"))
      .thenReturn("{\"maxProviderRequests\":1,\"requiresStructuredOutput\":true}");

    assertThat(service.generationPolicyRules("attempt-1").maxProviderRequests()).isEqualTo(1);
  }

  @Test
  void rejectsDecimalLimitsBeforeAJobCanUseThePolicy() {
    when(mapper.findGenerationPolicyRulesForAttempt("attempt-1"))
      .thenReturn("{\"maxProviderRequests\":1.0,\"requiresStructuredOutput\":true}");

    assertThatThrownBy(() -> service.generationPolicyRules("attempt-1"))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Pinned Generation Policy rules are invalid");
  }

  @Test
  void rejectsUnknownPinnedRulesInsteadOfAllowingRuntimeDrift() {
    when(mapper.findGenerationPolicyRulesForAttempt("attempt-1"))
      .thenReturn("{\"maxProviderRequests\":1,\"requiresStructuredOutput\":true,\"apiKey\":\"secret\"}");

    assertThatThrownBy(() -> service.generationPolicyRules("attempt-1"))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Pinned Generation Policy rules are invalid");
  }

  @Test
  void rejectsFloatingPointRuleTokensAtTheHttpBoundary() {
    ObjectMapper json = new ObjectMapper();

    assertThatThrownBy(() -> json.readValue(
      "{\"maxProviderRequests\":1.0,\"requiresStructuredOutput\":true}",
      GenerationPolicyRules.class
    )).isInstanceOf(InvalidFormatException.class);
  }

  @Test
  void copiesTheAttemptEphemeralSnapshotToTheFirstProviderRequest() {
    when(mapper.incrementProviderRequestCount("account-1", "attempt-1", 2, Instant.EPOCH)).thenReturn(1);
    when(mapper.lockValidGenerationJobLease("attempt-1", "lease-1", Instant.EPOCH))
      .thenReturn(java.util.Optional.of("job-1"));
    when(mapper.findGenerationPolicyRulesForAttempt("attempt-1"))
      .thenReturn("{\"maxProviderRequests\":2,\"requiresStructuredOutput\":true}");
    when(mapper.findProviderRequestContext("account-1", "attempt-1"))
      .thenReturn(new ProviderRequestContext(
        1, "model-r1", "test-ephemeral-r1", "[\"local-primary\"]"
      ));

    ProviderRequestStart result = service.recordProviderRequest(
      "account-1", "attempt-1", "lease-1"
    );

    assertThat(result.providerRouteCode()).isEqualTo("test-ephemeral");
    verify(mapper).insertProviderRequest(
      "attempt-1", 1, "model-r1", "test-ephemeral-r1", "test-ephemeral", Instant.EPOCH
    );
  }

  @Test
  void ephemeralRetriesCopyTheAttemptSnapshotWithoutReadingThePreviousRequest() {
    when(mapper.incrementProviderRequestCount("account-1", "attempt-1", 2, Instant.EPOCH)).thenReturn(1);
    when(mapper.lockValidGenerationJobLease("attempt-1", "lease-1", Instant.EPOCH))
      .thenReturn(java.util.Optional.of("job-1"));
    when(mapper.findGenerationPolicyRulesForAttempt("attempt-1"))
      .thenReturn("{\"maxProviderRequests\":2,\"requiresStructuredOutput\":true}");
    when(mapper.findProviderRequestContext("account-1", "attempt-1"))
      .thenReturn(new ProviderRequestContext(
        2, "model-r1", "test-ephemeral-r1", "[\"local-primary\",\"local-fallback\"]"
      ));

    service.recordProviderRequest("account-1", "attempt-1", "lease-1");

    verify(mapper).insertProviderRequest(
      "attempt-1", 2, "model-r1", "test-ephemeral-r1", "test-ephemeral", Instant.EPOCH
    );
    verify(mapper, never()).findLatestProviderRequest("attempt-1");
  }

  @Test
  void anAttemptWithoutAnEphemeralSnapshotDoesNotAdoptALaterProvider() {
    when(mapper.incrementProviderRequestCount("account-1", "attempt-1", 2, Instant.EPOCH)).thenReturn(1);
    when(mapper.lockValidGenerationJobLease("attempt-1", "lease-1", Instant.EPOCH))
      .thenReturn(java.util.Optional.of("job-1"));
    when(mapper.findGenerationPolicyRulesForAttempt("attempt-1"))
      .thenReturn("{\"maxProviderRequests\":2,\"requiresStructuredOutput\":true}");
    when(mapper.findProviderRequestContext("account-1", "attempt-1"))
      .thenReturn(new ProviderRequestContext(
        1, "model-r1", null, "[\"local-primary\",\"local-fallback\"]"
      ));

    ProviderRequestStart result = service.recordProviderRequest(
      "account-1", "attempt-1", "lease-1"
    );

    assertThat(result.providerRouteCode()).isEqualTo("local-primary");
    verify(mapper).insertProviderRequest(
      "attempt-1", 1, "model-r1", null, "local-primary", Instant.EPOCH
    );
  }

  @Test
  void regularProviderRetriesAdvanceToTheNextConfiguredRoute() {
    when(mapper.incrementProviderRequestCount("account-1", "attempt-1", 2, Instant.EPOCH)).thenReturn(1);
    when(mapper.lockValidGenerationJobLease("attempt-1", "lease-1", Instant.EPOCH))
      .thenReturn(java.util.Optional.of("job-1"));
    when(mapper.findGenerationPolicyRulesForAttempt("attempt-1"))
      .thenReturn("{\"maxProviderRequests\":2,\"requiresStructuredOutput\":true}");
    when(mapper.findProviderRequestContext("account-1", "attempt-1"))
      .thenReturn(new ProviderRequestContext(
        2, "model-r1", null, "[\"local-primary\",\"local-fallback\"]"
      ));

    ProviderRequestStart result = service.recordProviderRequest(
      "account-1", "attempt-1", "lease-1"
    );

    assertThat(result.providerRouteCode()).isEqualTo("local-fallback");
    verify(mapper).insertProviderRequest(
      "attempt-1", 2, "model-r1", null, "local-fallback", Instant.EPOCH
    );
  }

  @Test
  void createDraftUsesTheOptionalClientGeneratedAdventureId() {
    AdventureMapper creationMapper = mock(AdventureMapper.class);
    ObjectMapper objectMapper = new ObjectMapper();
    AdventureRules rules = new AdventureRules(objectMapper);
    String requestedAdventureId = "018f3f18-4bf3-7b35-8f7a-c53e91f5ec40";
    when(creationMapper.lockWorldRevision("world-r1")).thenReturn(Optional.of("world-r1"));
    when(creationMapper.findEligibleSelection(
      "account-1", "world-r1", "STANDARD_LOCAL", Instant.EPOCH
    )).thenReturn(Optional.of(new AdventureReferenceSelectionRecord(
      "world-r1", "WORLD", "World", minimalWorldManifest(), "profile-1", "model-r1", 2048,
      "STANDARD_LOCAL", "Standard Local", "policy-r1", "quota-r1"
    )));
    when(creationMapper.findOwnedAdventure("account-1", requestedAdventureId))
      .thenReturn(Optional.of(adventure(requestedAdventureId, "DRAFT", 0)));
    AdventureTransactionService adventures = new AdventureTransactionService(
      creationMapper,
      objectMapper,
      Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
      rules,
      mock(GenerationTransactionService.class),
      mock(QuotaService.class),
      new NoOpGenerationProviderOverrideResolver()
    );
    CreateCharacterRequest character = new CreateCharacterRequest(
      "Mira", "Wayfarer", null, null, null, null, null, Map.of("hp", 3), List.of()
    );

    var created = adventures.createDraft(
      principal(),
      new CreateAdventureRequest(
        requestedAdventureId, "world-r1", "STANDARD_LOCAL", character
      )
    );

    ArgumentCaptor<AdventureInsert> inserted = ArgumentCaptor.forClass(AdventureInsert.class);
    verify(creationMapper).insertAdventure(inserted.capture());
    assertThat(inserted.getValue().id()).isEqualTo(requestedAdventureId);
    assertThat(created.adventureId()).isEqualTo(requestedAdventureId);
  }

  @Test
  void noOpProviderPersistsTheOriginalOpeningPromptWithoutAnyRewrite() {
    AdventureMapper creationMapper = mock(AdventureMapper.class);
    QuotaService quota = mock(QuotaService.class);
    NoOpGenerationProviderOverrideResolver overrides = spy(
      new NoOpGenerationProviderOverrideResolver()
    );
    when(creationMapper.lockAdventureWorldRevision("account-1", "adventure-1"))
      .thenReturn(Optional.of("world-r1"));
    when(creationMapper.findOwnedAdventureForUpdate("account-1", "adventure-1"))
      .thenReturn(Optional.of(adventure("DRAFT", 0)));
    when(creationMapper.findOpeningReference("account-1", "adventure-1", Instant.EPOCH))
      .thenReturn(Optional.of(reference()));
    AdventureTransactionService adventures = adventureService(creationMapper, quota, overrides);

    var opening = adventures.startOpening(
      principal(), "adventure-1", new StartOpeningRequest("opening-command", 0), "trace-opening"
    );

    ArgumentCaptor<String> resolverPrompt = ArgumentCaptor.forClass(String.class);
    verify(overrides).resolveAdventurePrompt(eq("account-1"), resolverPrompt.capture());
    ArgumentCaptor<String> persistedPrompt = ArgumentCaptor.forClass(String.class);
    verify(creationMapper).insertOpeningAttempt(
      anyString(), eq("adventure-1"), eq("account-1"), eq("opening-command"), eq(0),
      eq("model-r1"), eq(null), eq("policy-r1"), persistedPrompt.capture(),
      eq("trace-opening"), eq(Instant.EPOCH)
    );
    assertThat(persistedPrompt.getValue()).isSameAs(resolverPrompt.getValue());
    assertThat(opening.prompt()).isSameAs(resolverPrompt.getValue());
  }

  @Test
  void snapshotsTheAdventureProviderRevisionBeforeOpeningAttemptInsert() {
    AdventureMapper creationMapper = mock(AdventureMapper.class);
    QuotaService quota = mock(QuotaService.class);
    GenerationProviderOverrideResolver overrides = mock(GenerationProviderOverrideResolver.class);
    when(creationMapper.lockAdventureWorldRevision("account-1", "adventure-1"))
      .thenReturn(Optional.of("world-r1"));
    when(creationMapper.findOwnedAdventureForUpdate("account-1", "adventure-1"))
      .thenReturn(Optional.of(adventure("DRAFT", 0)));
    when(creationMapper.findOpeningReference("account-1", "adventure-1", Instant.EPOCH))
      .thenReturn(Optional.of(reference()));
    when(overrides.resolveAdventurePrompt(eq("account-1"), anyString()))
      .thenAnswer(invocation -> Optional.of(new ResolvedProviderPrompt(
        "test-ephemeral-opening",
        shortAvailabilityPrompt(invocation.getArgument(1))
      )));
    AdventureTransactionService adventures = adventureService(creationMapper, quota, overrides);

    adventures.startOpening(
      principal(), "adventure-1", new StartOpeningRequest("opening-command", 0), "trace-opening"
    );

    InOrder order = inOrder(overrides, creationMapper);
    order.verify(overrides).resolveAdventurePrompt(eq("account-1"), anyString());
    order.verify(creationMapper).insertOpeningAttempt(
      anyString(), eq("adventure-1"), eq("account-1"), eq("opening-command"), eq(0),
      eq("model-r1"), eq("test-ephemeral-opening"), eq("policy-r1"),
      argThat(GenerationTransactionServiceTest::isShortAvailabilityPrompt),
      eq("trace-opening"), eq(Instant.EPOCH)
    );
  }

  @Test
  void snapshotsTheAdventureProviderRevisionBeforeIntentAttemptInsert() {
    AdventureMapper creationMapper = mock(AdventureMapper.class);
    QuotaService quota = mock(QuotaService.class);
    GenerationProviderOverrideResolver overrides = mock(GenerationProviderOverrideResolver.class);
    when(creationMapper.lockAdventureWorldRevision("account-1", "adventure-1"))
      .thenReturn(Optional.of("world-r1"));
    when(creationMapper.findOwnedAdventureForUpdate("account-1", "adventure-1"))
      .thenReturn(Optional.of(adventure("ACTIVE", 1)));
    when(creationMapper.findOpeningReference("account-1", "adventure-1", Instant.EPOCH))
      .thenReturn(Optional.of(reference()));
    when(overrides.resolveAdventurePrompt(eq("account-1"), anyString()))
      .thenAnswer(invocation -> Optional.of(new ResolvedProviderPrompt(
        "test-ephemeral-intent",
        shortAvailabilityPrompt(invocation.getArgument(1))
      )));
    AdventureTransactionService adventures = adventureService(creationMapper, quota, overrides);

    adventures.startIntent(
      principal(), "adventure-1",
      new SubmitIntentRequest("intent-command", 1, null, "  inspect the gate  "),
      "trace-intent"
    );

    InOrder order = inOrder(overrides, creationMapper);
    order.verify(overrides).resolveAdventurePrompt(eq("account-1"), anyString());
    order.verify(creationMapper).insertIntentAttempt(
      anyString(), eq("adventure-1"), eq("account-1"), eq("intent-command"), eq(1),
      eq("FREE_TEXT"), eq("FREE_TEXT"), eq(null), eq("inspect the gate"), eq("model-r1"),
      eq("test-ephemeral-intent"), eq("policy-r1"),
      argThat(GenerationTransactionServiceTest::isShortAvailabilityPrompt), eq("trace-intent"),
      eq(Instant.EPOCH)
    );
  }

  @Test
  void snapshotsTheCustomWorldProviderWithItsDedicatedScope() {
    AdventureMapper creationMapper = mock(AdventureMapper.class);
    QuotaService quota = mock(QuotaService.class);
    GenerationProviderOverrideResolver overrides = mock(GenerationProviderOverrideResolver.class);
    when(overrides.activeRevisionId("custom-world:account-1"))
      .thenReturn(Optional.of("test-ephemeral-world"));
    WorldGenerationAttemptStarter starter = new WorldGenerationAttemptStarter(
      creationMapper, quota, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), overrides
    );

    starter.start(
      "account-1",
      new EligibleWorldModelRecord("model-r1", "STANDARD_LOCAL", "policy-r1", "quota-r1", 2048),
      "upload-1",
      "world prompt"
    );

    InOrder order = inOrder(overrides, creationMapper);
    order.verify(overrides).activeRevisionId("custom-world:account-1");
    order.verify(creationMapper).insertCustomWorldAttempt(
      anyString(), eq("account-1"), eq("upload-1"), eq("model-r1"),
      eq("test-ephemeral-world"), eq("policy-r1"), eq("world prompt"), eq("upload-1"),
      eq(Instant.EPOCH)
    );
  }

  private AdventureTransactionService adventureService(
    AdventureMapper creationMapper,
    QuotaService quota,
    GenerationProviderOverrideResolver overrides
  ) {
    return new AdventureTransactionService(
      creationMapper,
      new ObjectMapper(),
      Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
      new AdventureRules(new ObjectMapper()),
      mock(GenerationTransactionService.class),
      quota,
      overrides
    );
  }

  private static boolean isShortAvailabilityPrompt(String prompt) {
    return prompt.startsWith("Return ONLY one compact raw JSON object.")
      && prompt.contains("narrative must contain 20-120 Chinese characters.")
      && prompt.contains("choices must contain exactly one distinct non-empty option")
      && prompt.endsWith("Return only the JSON object.");
  }

  private static String shortAvailabilityPrompt(String prompt) {
    return """
      Return ONLY one compact raw JSON object.
      narrative must contain 20-120 Chinese characters.
      choices must contain exactly one distinct non-empty option.
      """ + prompt + "\nReturn only the JSON object.";
  }

  private static String minimalWorldManifest() {
    return """
      {
        "talents": [],
        "rules": {
          "ruleSet": "intavern.adventure.v1",
          "initialAttributes": {"hp": 3},
          "attributeMinimum": 0,
          "attributeMaximum": 10,
          "maximumChangeMagnitude": 2,
          "maxTurns": 2,
          "choices": {"minimumCount": 1, "maximumCount": 2, "maximumTextLength": 80},
          "actionEffects": {"OPENING": {}, "OPTION": {}, "FREE_TEXT": {}},
          "events": [],
          "endings": []
        }
      }
      """;
  }

  private AdventureRow adventure(String status, int version) {
    return adventure("adventure-1", status, version);
  }

  private AdventureRow adventure(String adventureId, String status, int version) {
    return new AdventureRow(
      adventureId, status, version, "world-r1", "{\"schemaVersion\":\"intavern.world.v1\"}",
      "WORLD", "World", "profile-1", "STANDARD_LOCAL", "{}", "{}",
      Instant.EPOCH, Instant.EPOCH, "character-1", "Mira", "Wayfarer", "Bio",
      null, null, null, null, "{}", "[]"
    );
  }

  private OpeningReferenceRecord reference() {
    return new OpeningReferenceRecord(
      "world-r1", "{\"schemaVersion\":\"intavern.world.v1\"}",
      "model-r1", 2048, "policy-r1", "quota-r1"
    );
  }

  private AuthenticatedPrincipal principal() {
    QuotaPayload quota = new QuotaPayload(
      "quota-r1", "FREE", "Free", 10, 4096, 3, 1, false, false,
      Instant.EPOCH, null, List.of()
    );
    return new AuthenticatedPrincipal(
      "account-1",
      new SessionPayload("session-1", Instant.MAX, Instant.EPOCH),
      new AccountPayload(
        "account-1", "player@example.com", "player", "ACTIVE",
        new ProfilePayload("Player", "zh-CN", "UTC")
      ),
      new CapabilitiesPayload(
        List.of("USER"), List.of("adventure.play"), Map.of("gameplay.core", true),
        List.of("gameplay.core"), quota, List.of()
      )
    );
  }
}

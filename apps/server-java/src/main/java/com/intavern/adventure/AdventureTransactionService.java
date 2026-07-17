package com.intavern.adventure;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.adventure.AdventurePayloads.AdventurePayload;
import com.intavern.adventure.AdventurePayloads.AdventureOptionPayload;
import com.intavern.adventure.AdventurePayloads.AdventureSnapshotPayload;
import com.intavern.adventure.AdventurePayloads.CharacterPayload;
import com.intavern.adventure.AdventurePayloads.ChoicePayload;
import com.intavern.adventure.AdventurePayloads.OpeningAttemptPayload;
import com.intavern.adventure.AdventurePayloads.ModelProfileOptionPayload;
import com.intavern.adventure.AdventurePayloads.TurnPayload;
import com.intavern.adventure.dto.CreateAdventureRequest;
import com.intavern.adventure.dto.CreateCharacterRequest;
import com.intavern.adventure.dto.StartOpeningRequest;
import com.intavern.adventure.dto.SubmitIntentRequest;
import com.intavern.adventure.persistence.AdventureInsert;
import com.intavern.adventure.persistence.AdventureMapper;
import com.intavern.adventure.persistence.AdventureOptionRecord;
import com.intavern.adventure.persistence.AdventureReferenceSelectionRecord;
import com.intavern.adventure.persistence.AdventureRow;
import com.intavern.adventure.persistence.AdventureTurnRow;
import com.intavern.adventure.persistence.CharacterInsert;
import com.intavern.adventure.persistence.OpeningAttemptRow;
import com.intavern.adventure.persistence.OpeningReferenceRecord;
import com.intavern.adventure.persistence.AdventureTurnInsert;
import com.intavern.generation.NarrativeModelClient.GenerationResponse;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.security.AuthenticatedPrincipal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdventureTransactionService {

  private static final TypeReference<Map<String, Integer>> ATTRIBUTE_MAP = new TypeReference<>() {
  };
  private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
  };

  private final AdventureMapper mapper;
  private final ObjectMapper objectMapper;
  private final Clock clock;
  private final AdventureRules adventureRules;

  public AdventureTransactionService(
    AdventureMapper mapper,
    ObjectMapper objectMapper,
    Clock clock,
    AdventureRules adventureRules
  ) {
    this.mapper = mapper;
    this.objectMapper = objectMapper;
    this.clock = clock;
    this.adventureRules = adventureRules;
  }

  @Transactional
  public AdventurePayload createDraft(AuthenticatedPrincipal principal, CreateAdventureRequest request) {
    assertCanPlay(principal);
    Instant now = clock.instant();
    AdventureReferenceSelectionRecord selection = mapper.findEligibleSelection(
      principal.accountId(),
      request.worldRevisionId(),
      request.modelProfileCode(),
      now
    ).orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED));

    String characterId = UUID.randomUUID().toString();
    String adventureId = UUID.randomUUID().toString();
    CreateCharacterRequest character = request.character();
    try {
      adventureRules.validateInitialAttributes(
        adventureRules.parseConfig(selection.worldManifestJson()),
        character.attributes()
      );
    } catch (AdventureRules.InvalidRuleInputException exception) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    String attributesJson = json(character.attributes());
    mapper.insertCharacter(new CharacterInsert(
      characterId,
      principal.accountId(),
      selection.worldRevisionId(),
      character.name(),
      character.className(),
      character.bio(),
      character.age(),
      character.gender(),
      character.personality(),
      character.origin(),
      attributesJson,
      json(character.talentIds()),
      now
    ));
    mapper.insertAdventure(new AdventureInsert(
      adventureId,
      principal.accountId(),
      characterId,
      selection.worldRevisionId(),
      selection.modelProfileId(),
      attributesJson,
      json(Map.of("attributes", character.attributes(), "choices", List.of())),
      now
    ));
    return mapper.findOwnedAdventure(principal.accountId(), adventureId)
      .map(this::payload)
      .orElseThrow(() -> new IllegalStateException("Created Draft Adventure could not be reloaded"));
  }

  @Transactional(readOnly = true)
  public AdventurePayload detail(String accountId, String adventureId) {
    return mapper.findOwnedAdventure(accountId, adventureId)
      .map(this::payload)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
  }

  @Transactional(readOnly = true)
  public List<AdventurePayload> list(String accountId) {
    return mapper.listOwnedAdventures(accountId).stream().map(this::payload).toList();
  }

  @Transactional(readOnly = true)
  public List<AdventureOptionPayload> options(AuthenticatedPrincipal principal) {
    assertCanPlay(principal);
    Map<String, AdventureOptionAccumulator> options = new LinkedHashMap<>();
    for (AdventureOptionRecord row : mapper.listAdventureOptions(principal.accountId(), clock.instant())) {
      AdventureOptionAccumulator option = options.computeIfAbsent(
        row.worldRevisionId(),
        ignored -> new AdventureOptionAccumulator(row.worldCode(), row.worldName())
      );
      option.modelProfiles.add(new ModelProfileOptionPayload(
        row.modelProfileCode(),
        row.modelProfileName(),
        row.capabilityTier()
      ));
    }
    return options.entrySet().stream()
      .map(entry -> new AdventureOptionPayload(
        entry.getKey(),
        entry.getValue().worldCode,
        entry.getValue().worldName,
        List.copyOf(entry.getValue().modelProfiles)
      ))
      .toList();
  }

  @Transactional
  public OpeningStart startOpening(
    AuthenticatedPrincipal principal,
    String adventureId,
    StartOpeningRequest request
  ) {
    assertCanPlay(principal);
    AdventureRow adventure = mapper.findOwnedAdventureForUpdate(principal.accountId(), adventureId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    OpeningAttemptRow existing = mapper.findAttemptByCommand(
      principal.accountId(),
      adventureId,
      request.commandId()
    ).orElse(null);
    if (existing != null) {
      return new OpeningStart(
        existing.attemptId(),
        existing.modelProfileRevisionId(),
        null,
        false
      );
    }
    if (!"DRAFT".equals(adventure.status()) || adventure.version() != request.expectedVersion()) {
      throw conflict(adventure);
    }
    if (mapper.countActiveAttempts(adventureId) > 0) {
      throw conflict(adventure);
    }
    Instant now = clock.instant();
    OpeningReferenceRecord reference = mapper.findOpeningReference(principal.accountId(), adventureId, now)
      .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED));
    String attemptId = UUID.randomUUID().toString();
    mapper.insertOpeningAttempt(
      attemptId,
      adventureId,
      principal.accountId(),
      request.commandId(),
      request.expectedVersion(),
      reference.modelProfileRevisionId(),
      reference.generationPolicyReleaseId(),
      now
    );
    mapper.insertQuotaReservation(
      UUID.randomUUID().toString(),
      attemptId,
      principal.accountId(),
      adventureId,
      reference.quotaPlanRevisionId(),
      now
    );
    return new OpeningStart(
      attemptId,
      reference.modelProfileRevisionId(),
      openingPrompt(reference, adventure),
      true
    );
  }

  @Transactional
  public OpeningAttemptPayload completeOpening(
    AuthenticatedPrincipal principal,
    String attemptId,
    OpeningProposalParser.OpeningProposal proposal,
    GenerationResponse generation,
    String traceId
  ) {
    OpeningAttemptRow attempt = mapper.findAttemptForUpdate(principal.accountId(), attemptId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (!"STARTED".equals(attempt.status())) {
      return attemptPayload(principal.accountId(), attempt);
    }
    AdventureRow adventure = mapper.findOwnedAdventureForUpdate(principal.accountId(), attempt.adventureId())
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (!"DRAFT".equals(adventure.status()) || adventure.version() != attempt.expectedVersion()) {
      throw conflict(adventure);
    }

    return commitTurn(principal, attempt, adventure, proposal, generation, traceId, "OPENING", 1);
  }

  @Transactional
  public IntentStart startIntent(
    AuthenticatedPrincipal principal,
    String adventureId,
    SubmitIntentRequest request
  ) {
    assertCanPlay(principal);
    AdventureRow adventure = mapper.findOwnedAdventureForUpdate(principal.accountId(), adventureId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    OpeningAttemptRow existing = mapper.findAttemptByCommand(
      principal.accountId(), adventureId, request.commandId()
    ).orElse(null);
    if (existing != null) {
      return new IntentStart(existing.attemptId(), existing.modelProfileRevisionId(), null, false);
    }
    if (!"ACTIVE".equals(adventure.status()) || adventure.version() != request.expectedVersion()) {
      throw conflict(adventure);
    }
    if (mapper.countActiveAttempts(adventureId) > 0) {
      throw conflict(adventure);
    }
    boolean hasChoice = request.choiceId() != null && !request.choiceId().isBlank();
    String freeText = request.freeText() == null ? null : request.freeText().trim();
    boolean hasFreeText = freeText != null && !freeText.isEmpty();
    if (hasChoice == hasFreeText) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    Map<String, Integer> attributes = read(adventure.currentAttributesJson(), ATTRIBUTE_MAP);
    AdventureSnapshotPayload current = snapshot(adventure.snapshotJson(), attributes);
    if (hasChoice && current.choices().stream().noneMatch(choice -> choice.choiceId().equals(request.choiceId()))) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    Instant now = clock.instant();
    OpeningReferenceRecord reference = mapper.findOpeningReference(principal.accountId(), adventureId, now)
      .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED));
    String kind = hasChoice ? "CHOICE" : "FREE_TEXT";
    String attemptId = UUID.randomUUID().toString();
    mapper.insertIntentAttempt(
      attemptId,
      adventureId,
      principal.accountId(),
      request.commandId(),
      request.expectedVersion(),
      kind,
      kind,
      hasChoice ? request.choiceId().trim() : null,
      hasFreeText ? freeText : null,
      reference.modelProfileRevisionId(),
      reference.generationPolicyReleaseId(),
      now
    );
    mapper.insertQuotaReservation(
      UUID.randomUUID().toString(), attemptId, principal.accountId(), adventureId,
      reference.quotaPlanRevisionId(), now
    );
    return new IntentStart(
      attemptId,
      reference.modelProfileRevisionId(),
      intentPrompt(reference, adventure, hasChoice ? request.choiceId().trim() : freeText),
      true
    );
  }

  @Transactional
  public OpeningAttemptPayload completeIntent(
    AuthenticatedPrincipal principal,
    String attemptId,
    OpeningProposalParser.OpeningProposal proposal,
    GenerationResponse generation,
    String traceId
  ) {
    OpeningAttemptRow attempt = mapper.findAttemptForUpdate(principal.accountId(), attemptId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (!"STARTED".equals(attempt.status())) {
      return attemptPayload(principal.accountId(), attempt);
    }
    AdventureRow adventure = mapper.findOwnedAdventureForUpdate(principal.accountId(), attempt.adventureId())
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (!"ACTIVE".equals(adventure.status()) || adventure.version() != attempt.expectedVersion()) {
      throw conflict(adventure);
    }
    int turnNo = adventure.version() + 1;
    String actionType = "CHOICE".equals(attempt.kind()) ? "OPTION" : "FREE_TEXT";
    return commitTurn(principal, attempt, adventure, proposal, generation, traceId, actionType, turnNo);
  }

  private OpeningAttemptPayload commitTurn(
    AuthenticatedPrincipal principal,
    OpeningAttemptRow attempt,
    AdventureRow adventure,
    OpeningProposalParser.OpeningProposal proposal,
    GenerationResponse generation,
    String traceId,
    String actionType,
    int turnNo
  ) {
    Instant now = clock.instant();
    String turnId = UUID.randomUUID().toString();
    AdventureRules.Evaluation evaluation = evaluate(
      adventure,
      actionType,
      turnNo,
      proposal.choices()
    );
    List<ChoicePayload> choices = evaluation.choices().stream()
      .map(text -> new ChoicePayload(UUID.randomUUID().toString(), text))
      .toList();
    String choicesJson = json(choices);
    String snapshotJson = json(Map.of(
      "narrative", proposal.narrative(), "choices", choices, "attributes", evaluation.attributesAfter()
    ));
    mapper.insertTurn(new AdventureTurnInsert(
      turnId, adventure.adventureId(), attempt.attemptId(), turnNo,
      actionType, proposal.narrative(), choicesJson,
      json(evaluation.attributesBefore()), json(evaluation.attributesAfter()),
      eventJson(evaluation), json(evaluation.attributeChanges()), traceId,
      generation.rawOutput(), attempt.generationPolicyReleaseId(), evaluation.ruleVersion(),
      acceptedRuleFacts(evaluation), now
    ));
    String nextStatus = evaluation.ended() ? "FINISHED" : "ACTIVE";
    int updated = "OPENING".equals(actionType)
      ? mapper.activateAdventureWithOpening(
        adventure.adventureId(), attempt.expectedVersion(), choicesJson, snapshotJson,
        json(evaluation.attributesAfter()), nextStatus, generation.providerModel(), now
      )
      : mapper.activateAdventureWithIntent(
        adventure.adventureId(), attempt.expectedVersion(), turnNo, choicesJson, snapshotJson,
        json(evaluation.attributesAfter()), nextStatus, generation.providerModel(), now
      );
    if (updated != 1) {
      throw conflict(adventure);
    }
    mapper.markAttemptSucceeded(
      attempt.attemptId(), generation.providerModel(), generation.promptTokens(), generation.completionTokens(), now
    );
    mapper.settleReservation(
      attempt.attemptId(), generation.promptTokens() + generation.completionTokens(), now
    );
    mapper.insertQuotaUsage(
      UUID.randomUUID().toString(), attempt.reservationId(), attempt.attemptId(), principal.accountId(),
      adventure.adventureId(), turnId, generation.promptTokens(), generation.completionTokens(), now
    );
    OpeningAttemptRow completed = mapper.findAttemptByCommand(
      principal.accountId(), adventure.adventureId(), attempt.commandId()
    ).orElseThrow();
    return attemptPayload(principal.accountId(), completed);
  }

  @Transactional
  public OpeningAttemptPayload failOpening(
    AuthenticatedPrincipal principal,
    String attemptId,
    String status,
    String failureCode,
    String failureMessage
  ) {
    OpeningAttemptRow attempt = mapper.findAttemptForUpdate(principal.accountId(), attemptId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if ("STARTED".equals(attempt.status())) {
      Instant now = clock.instant();
      mapper.markAttemptFailed(attemptId, status, failureCode, failureMessage, now);
      mapper.releaseReservation(attemptId, now);
      attempt = mapper.findAttemptByCommand(
        principal.accountId(),
        attempt.adventureId(),
        attempt.commandId()
      ).orElseThrow();
    }
    return attemptPayload(principal.accountId(), attempt);
  }

  @Transactional(readOnly = true)
  public OpeningAttemptPayload openingResult(String accountId, String attemptId) {
    OpeningAttemptRow attempt = mapper.findAttempt(accountId, attemptId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    return attemptPayload(accountId, attempt);
  }

  @Transactional
  public void recordProviderRequest(String accountId, String attemptId) {
    if (mapper.incrementProviderRequestCount(accountId, attemptId, clock.instant()) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
  }

  private void assertCanPlay(AuthenticatedPrincipal principal) {
    if (!"ACTIVE".equals(principal.account().status())
      || !Boolean.TRUE.equals(principal.capabilities().featureFlags().get("gameplay.core"))
      || principal.capabilities().currentQuota() == null) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
  }

  private AdventurePayload payload(AdventureRow row) {
    Map<String, Integer> characterAttributes = read(row.attributesJson(), ATTRIBUTE_MAP);
    Map<String, Integer> currentAttributes = read(row.currentAttributesJson(), ATTRIBUTE_MAP);
    AdventureSnapshotPayload snapshot = snapshot(row.snapshotJson(), currentAttributes);
    List<TurnPayload> turns = mapper.listTurns(row.adventureId()).stream().map(this::turnPayload).toList();
    return new AdventurePayload(
      row.adventureId(),
      apiStatus(row.status()),
      row.version(),
      row.worldRevisionId(),
      row.worldCode(),
      row.worldName(),
      row.preferredModelProfileCode(),
      new CharacterPayload(
        row.characterId(),
        row.characterName(),
        row.className(),
        row.bio(),
        row.age(),
        row.gender(),
        row.personality(),
        row.origin(),
        characterAttributes,
        read(row.talentsJson(), STRING_LIST)
      ),
      snapshot,
      turns,
      row.createdAt(),
      row.updatedAt()
    );
  }

  private OpeningAttemptPayload attemptPayload(String accountId, OpeningAttemptRow attempt) {
    AdventurePayload adventure = mapper.findOwnedAdventure(accountId, attempt.adventureId())
      .map(this::payload)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    return new OpeningAttemptPayload(
      attempt.attemptId(),
      attempt.commandId(),
      attempt.status(),
      attempt.failureCode(),
      attempt.failureMessage(),
      attempt.createdAt(),
      attempt.completedAt(),
      adventure
    );
  }

  private AdventureSnapshotPayload snapshot(String snapshotJson, Map<String, Integer> attributes) {
    try {
      var root = objectMapper.readTree(snapshotJson);
      String narrative = root.path("narrative").isTextual() ? root.path("narrative").asText() : null;
      List<ChoicePayload> choices = objectMapper.convertValue(
        root.path("choices"),
        new TypeReference<List<ChoicePayload>>() {
        }
      );
      return new AdventureSnapshotPayload(narrative, choices == null ? List.of() : choices, attributes);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Persisted Adventure snapshot is invalid", exception);
    }
  }

  private TurnPayload turnPayload(AdventureTurnRow row) {
    JsonNode event = tree(row.eventJson());
    JsonNode ruleFacts = tree(row.ruleFactsJson());
    return new TurnPayload(
      row.turnId(),
      row.turnNo(),
      row.actionType(),
      row.storyText(),
      read(row.choicesJson(), new TypeReference<List<ChoicePayload>>() {
      }),
      textOrNull(event.path("code")),
      textOrNull(event.path("description")),
      read(row.scoreChangesJson(), ATTRIBUTE_MAP),
      row.promptVersion(),
      row.ruleVersion(),
      textOrNull(ruleFacts.path("endingType")),
      row.createdAt()
    );
  }

  private AdventureRules.Evaluation evaluate(
    AdventureRow adventure,
    String actionType,
    int turnNo,
    List<String> proposedChoices
  ) {
    AdventureRules.RulesConfig config = adventureRules.parseConfig(adventure.worldManifestJson());
    Map<String, Integer> lastEventTurns = new LinkedHashMap<>();
    for (AdventureTurnRow turn : mapper.listTurns(adventure.adventureId())) {
      String eventCode = textOrNull(tree(turn.eventJson()).path("code"));
      if (eventCode != null) {
        lastEventTurns.put(eventCode, turn.turnNo());
      }
    }
    return adventureRules.evaluate(
      config,
      adventure.worldRevisionId(),
      actionType,
      turnNo,
      read(adventure.currentAttributesJson(), ATTRIBUTE_MAP),
      proposedChoices,
      lastEventTurns,
      ThreadLocalRandom.current().nextInt()
    );
  }

  private String eventJson(AdventureRules.Evaluation evaluation) {
    if (evaluation.eventCode() == null) {
      return json(Map.of());
    }
    return json(Map.of(
      "code", evaluation.eventCode(),
      "description", evaluation.eventDescription(),
      "effects", evaluation.eventEffects()
    ));
  }

  private String acceptedRuleFacts(AdventureRules.Evaluation evaluation) {
    Map<String, Object> facts = new LinkedHashMap<>(evaluation.facts());
    facts.put("proposalValidationOutcome", "ACCEPTED");
    return json(facts);
  }

  private String openingPrompt(OpeningReferenceRecord reference, AdventureRow adventure) {
    return """
      Generate one opening Narrative Proposal as JSON with fields narrative and choices.
      World Revision: %s
      Character: %s, class %s, bio %s
      """.formatted(
      reference.worldManifestJson(),
      adventure.characterName(),
      adventure.className(),
      adventure.bio() == null ? "" : adventure.bio()
    );
  }

  private String intentPrompt(OpeningReferenceRecord reference, AdventureRow adventure, String intent) {
    return """
      Generate one Narrative Proposal as JSON with fields narrative and choices.
      World Revision: %s
      Current Adventure Snapshot: %s
      Player Intent: %s
      """.formatted(reference.worldManifestJson(), adventure.snapshotJson(), intent);
  }

  private BusinessException conflict(AdventureRow adventure) {
    return new BusinessException(
      ErrorCode.CONFLICT,
      new AdventureConflictPayload(
        adventure.adventureId(),
        apiStatus(adventure.status()),
        adventure.version(),
        mapper.findActiveAttemptId(adventure.adventureId()).orElse(null)
      )
    );
  }

  private String json(Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JsonProcessingException exception) {
      throw new IllegalArgumentException("Adventure input is not valid JSON", exception);
    }
  }

  private JsonNode tree(String value) {
    try {
      return objectMapper.readTree(value);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Persisted Adventure JSON is invalid", exception);
    }
  }

  private String textOrNull(JsonNode node) {
    return node.isTextual() && !node.textValue().isBlank() ? node.textValue() : null;
  }

  private String apiStatus(String persistedStatus) {
    return "FINISHED".equals(persistedStatus) ? "COMPLETED" : persistedStatus;
  }

  private <T> T read(String value, TypeReference<T> type) {
    try {
      return objectMapper.readValue(value, type);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Persisted Adventure JSON is invalid", exception);
    }
  }

  public record OpeningStart(
    String attemptId,
    String modelProfileRevisionId,
    String prompt,
    boolean shouldGenerate
  ) {
  }

  public record IntentStart(
    String attemptId,
    String modelProfileRevisionId,
    String prompt,
    boolean shouldGenerate
  ) {
  }

  private static final class AdventureOptionAccumulator {

    private final String worldCode;
    private final String worldName;
    private final List<ModelProfileOptionPayload> modelProfiles = new java.util.ArrayList<>();

    private AdventureOptionAccumulator(String worldCode, String worldName) {
      this.worldCode = worldCode;
      this.worldName = worldName;
    }
  }
}

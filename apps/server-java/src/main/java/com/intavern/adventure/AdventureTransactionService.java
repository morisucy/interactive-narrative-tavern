package com.intavern.adventure;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.adventure.AdventurePayloads.AdventurePayload;
import com.intavern.adventure.AdventurePayloads.AdventureAttributeOptionPayload;
import com.intavern.adventure.AdventurePayloads.AdventureTalentOptionPayload;
import com.intavern.adventure.AdventurePayloads.AdventureOptionPayload;
import com.intavern.adventure.AdventurePayloads.AdventureLegacyPayload;
import com.intavern.adventure.AdventurePayloads.AdventureSnapshotPayload;
import com.intavern.adventure.AdventurePayloads.CharacterPayload;
import com.intavern.adventure.AdventurePayloads.ChoicePayload;
import com.intavern.adventure.AdventurePayloads.GenerationAttemptPayload;
import com.intavern.adventure.AdventurePayloads.ModelProfileOptionPayload;
import com.intavern.adventure.AdventurePayloads.TurnPayload;
import com.intavern.adventure.dto.CreateAdventureRequest;
import com.intavern.adventure.dto.CreateCharacterRequest;
import com.intavern.adventure.dto.CreateLegacyCharacterRequest;
import com.intavern.adventure.dto.CreateLegacySuccessorRequest;
import com.intavern.adventure.dto.ChangeModelProfileRequest;
import com.intavern.adventure.dto.StartOpeningRequest;
import com.intavern.adventure.dto.SubmitIntentRequest;
import com.intavern.adventure.persistence.AdventureInsert;
import com.intavern.adventure.persistence.AdventureLegacyContextRecord;
import com.intavern.adventure.persistence.AdventureLegacyRecord;
import com.intavern.adventure.persistence.AdventureMapper;
import com.intavern.adventure.persistence.AdventureOptionRecord;
import com.intavern.adventure.persistence.AdventureReferenceSelectionRecord;
import com.intavern.adventure.persistence.AdventureRow;
import com.intavern.adventure.persistence.AdventureTurnInsert;
import com.intavern.adventure.persistence.AdventureTurnRow;
import com.intavern.adventure.persistence.CharacterInsert;
import com.intavern.adventure.persistence.GenerationAttemptRow;
import com.intavern.adventure.persistence.OpeningReferenceRecord;
import com.intavern.generation.GenerationProviderOverrideResolver;
import com.intavern.generation.NarrativeModelClient.GenerationResponse;
import com.intavern.quota.QuotaService;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.security.AuthenticatedPrincipal;
import java.time.Clock;
import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.TreeSet;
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
  private final GenerationTransactionService generationTransactions;
  private final QuotaService quotaService;
  private final GenerationProviderOverrideResolver providerOverrides;

  public AdventureTransactionService(
    AdventureMapper mapper,
    ObjectMapper objectMapper,
    Clock clock,
    AdventureRules adventureRules,
    GenerationTransactionService generationTransactions,
    QuotaService quotaService,
    GenerationProviderOverrideResolver providerOverrides
  ) {
    this.mapper = mapper;
    this.objectMapper = objectMapper;
    this.clock = clock;
    this.adventureRules = adventureRules;
    this.generationTransactions = generationTransactions;
    this.quotaService = quotaService;
    this.providerOverrides = providerOverrides;
  }

  @Transactional
  public AdventurePayload createDraft(AuthenticatedPrincipal principal, CreateAdventureRequest request) {
    assertCanPlay(principal);
    lockWorldRevision(request.worldRevisionId());
    assertWorldNotBlocked(request.worldRevisionId());
    Instant now = clock.instant();
    AdventureReferenceSelectionRecord selection = mapper.findEligibleSelection(
      principal.accountId(),
      request.worldRevisionId(),
      request.modelProfileCode(),
      now
    ).orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED));

    String characterId = UUID.randomUUID().toString();
    String adventureId = request.adventureId() == null
      ? UUID.randomUUID().toString()
      : request.adventureId();
    CreateCharacterRequest character = request.character();
    try {
      AdventureRules.RulesConfig rules = adventureRules.parseConfig(selection.worldManifestJson());
      adventureRules.validateInitialAttributes(rules, character.attributes());
      adventureRules.validateInitialTalents(rules, character.talentIds());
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

  @Transactional
  public AdventurePayload createLegacySuccessor(
    AuthenticatedPrincipal principal,
    String predecessorAdventureId,
    CreateLegacySuccessorRequest request
  ) {
    assertCanPlay(principal);
    String accountId = principal.accountId();
    AdventureRow predecessor = mapper.findOwnedAdventureForUpdate(accountId, predecessorAdventureId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    String commandId = request.commandId().trim();
    String requestHash = legacyRequestHash(request);
    AdventureLegacyRecord existing = mapper.findLegacyByPredecessor(accountId, predecessorAdventureId).orElse(null);
    if (existing != null) {
      if (existing.commandId().equals(commandId) && existing.requestHash().equals(requestHash)) {
        return mapper.findOwnedAdventure(accountId, existing.successorAdventureId())
          .map(this::payload)
          .orElseThrow(() -> new IllegalStateException("Legacy successor could not be reloaded"));
      }
      throw new BusinessException(ErrorCode.CONFLICT, Map.of(
        "reason", "A successor already exists for this completed Adventure",
        "successorAdventureId", existing.successorAdventureId()
      ));
    }
    if (!"FINISHED".equals(predecessor.status())) {
      throw new BusinessException(ErrorCode.CONFLICT, Map.of(
        "reason", "New Game Plus requires a Completed predecessor Adventure"
      ));
    }

    lockWorldRevisions(predecessor.worldRevisionId(), request.worldRevisionId());
    assertWorldNotBlocked(predecessor.worldRevisionId());
    assertWorldNotBlocked(request.worldRevisionId());
    Instant now = clock.instant();
    AdventureReferenceSelectionRecord target = mapper.findEligibleSelection(
      accountId, request.worldRevisionId(), request.modelProfileCode().trim(), now
    ).orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED));

    AdventureRules.RulesConfig sourceRules = adventureRules.parseConfig(predecessor.worldManifestJson());
    AdventureRules.RulesConfig targetRules = adventureRules.parseConfig(target.worldManifestJson());
    AdventureLegacyRecord incoming = mapper.findLegacyBySuccessor(accountId, predecessorAdventureId).orElse(null);
    Map<String, Integer> previousBonuses = incoming == null
      ? Map.of()
      : legacyAttributeBonuses(incoming.derivedFactsJson());
    AdventureRules.LegacyBenefits benefits;
    try {
      benefits = adventureRules.deriveLegacyBenefits(
        sourceRules,
        targetRules,
        read(predecessor.currentAttributesJson(), ATTRIBUTE_MAP),
        previousBonuses
      );
    } catch (AdventureRules.NewGamePlusUnavailableException exception) {
      throw new BusinessException(ErrorCode.CAPABILITY_UNAVAILABLE, Map.of(
        "capability", "new-game-plus", "reason", "PINNED_RULES_INELIGIBLE", "retryable", false
      ));
    } catch (AdventureRules.InvalidRuleInputException exception) {
      throw new BusinessException(ErrorCode.CONFLICT, Map.of("reason", exception.getMessage()));
    }

    int cycleNo = incoming == null ? 2 : incoming.cycleNo() + 1;
    String characterId = UUID.randomUUID().toString();
    String successorAdventureId = UUID.randomUUID().toString();
    String attributesJson = json(benefits.successorInitialAttributes());
    CreateLegacyCharacterRequest character = request.character();
    mapper.insertCharacter(new CharacterInsert(
      characterId, accountId, target.worldRevisionId(), character.name().trim(),
      character.className().trim(), normalized(character.bio()), normalized(character.age()), normalized(character.gender()),
      normalized(character.personality()), normalized(character.origin()), attributesJson,
      json(benefits.unlockedTalentIds()), now
    ));
    mapper.insertAdventure(new AdventureInsert(
      successorAdventureId, accountId, characterId, target.worldRevisionId(), target.modelProfileId(),
      attributesJson, json(Map.of("attributes", benefits.successorInitialAttributes(), "choices", List.of())), now
    ));

    Map<String, Object> facts = new LinkedHashMap<>();
    facts.put("sourceRuleVersion", predecessor.worldRevisionId());
    facts.put("sourceRuleSet", sourceRules.ruleSet());
    facts.put("targetRuleVersion", target.worldRevisionId());
    facts.put("targetRuleSet", targetRules.ruleSet());
    facts.put("predecessorFinalAttributes", read(predecessor.currentAttributesJson(), ATTRIBUTE_MAP));
    facts.put("previousAttributeBonuses", previousBonuses);
    facts.put("cumulativeAttributeBonuses", benefits.cumulativeAttributeBonuses());
    facts.put("appliedAttributeBonuses", benefits.appliedAttributeBonuses());
    facts.put("successorInitialAttributes", benefits.successorInitialAttributes());
    facts.put("unlockedTalentIds", benefits.unlockedTalentIds());
    mapper.insertAdventureLegacy(
      UUID.randomUUID().toString(), accountId, predecessorAdventureId, successorAdventureId,
      commandId, requestHash, cycleNo, predecessor.worldRevisionId(), target.worldRevisionId(),
      sourceRules.ruleSet(), targetRules.ruleSet(), json(facts), now
    );
    return mapper.findOwnedAdventure(accountId, successorAdventureId)
      .map(this::payload)
      .orElseThrow(() -> new IllegalStateException("Created Legacy successor could not be reloaded"));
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
        ignored -> {
          AdventureRules.RulesConfig rules = adventureRules.parseConfig(row.worldManifestJson());
          return new AdventureOptionAccumulator(
            row.worldCode(),
            row.worldName(),
            row.official(),
            row.owned(),
            optionAttributes(rules),
            optionTalents(row.worldManifestJson(), adventureRules.initialTalentIds(rules))
          );
        }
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
        entry.getValue().official,
        entry.getValue().owned,
        List.copyOf(entry.getValue().modelProfiles),
        entry.getValue().attributes,
        entry.getValue().talents
      ))
      .toList();
  }

  private List<AdventureAttributeOptionPayload> optionAttributes(AdventureRules.RulesConfig rules) {
    return rules.initialAttributes().entrySet().stream()
      // JSONB does not preserve object-key order; expose a deterministic API order instead.
      .sorted(Map.Entry.comparingByKey())
      .map(entry -> new AdventureAttributeOptionPayload(
        entry.getKey(), entry.getValue(), rules.attributeMinimum(), rules.attributeMaximum()
      ))
      .toList();
  }

  private List<AdventureTalentOptionPayload> optionTalents(String manifestJson, Set<String> eligibleTalentIds) {
    JsonNode talents = tree(manifestJson).path("talents");
    if (!talents.isArray()) return List.of();
    List<AdventureTalentOptionPayload> options = new java.util.ArrayList<>();
    talents.forEach(talent -> {
      String id = textOrNull(talent.path("id"));
      String name = textOrNull(talent.path("name"));
      String description = textOrNull(talent.path("description"));
      if (id != null && eligibleTalentIds.contains(id) && name != null && description != null) {
        options.add(new AdventureTalentOptionPayload(id, name, description));
      }
    });
    return List.copyOf(options);
  }

  @Transactional
  public AdventurePayload changeModelProfile(
    AuthenticatedPrincipal principal,
    String adventureId,
    ChangeModelProfileRequest request
  ) {
    assertCanPlay(principal);
    String worldRevisionId = lockAdventureWorldRevision(principal.accountId(), adventureId);
    assertWorldNotBlocked(worldRevisionId);
    AdventureRow adventure = mapper.findOwnedAdventureForUpdate(principal.accountId(), adventureId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (!"ACTIVE".equals(adventure.status()) || adventure.version() != request.expectedVersion()
      || mapper.countActiveAttempts(adventureId) > 0) {
      throw conflict(adventure);
    }
    String modelProfileId = mapper.findEligibleModelProfileId(
      principal.accountId(), adventureId, request.modelProfileCode().trim(), clock.instant()
    ).orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED));
    if (modelProfileId.equals(adventure.preferredModelProfileId())) {
      return payload(adventure);
    }
    int updated = mapper.updatePreferredModelProfile(
      principal.accountId(), adventureId, request.expectedVersion(), modelProfileId, clock.instant()
    );
    if (updated != 1) {
      throw conflict(adventure);
    }
    return mapper.findOwnedAdventure(principal.accountId(), adventureId)
      .map(this::payload)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
  }

  @Transactional
  public OpeningStart startOpening(
    AuthenticatedPrincipal principal,
    String adventureId,
    StartOpeningRequest request,
    String traceId
  ) {
    assertCanPlay(principal);
    String worldRevisionId = lockAdventureWorldRevision(principal.accountId(), adventureId);
    assertWorldNotBlocked(worldRevisionId);
    AdventureRow adventure = mapper.findOwnedAdventureForUpdate(principal.accountId(), adventureId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    GenerationAttemptRow existing = mapper.findAttemptByCommand(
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
    String basePrompt = openingPrompt(reference, adventure);
    var providerOverride = providerOverrides.resolveAdventurePrompt(principal.accountId(), basePrompt);
    String ephemeralRevisionId = providerOverride
      .map(GenerationProviderOverrideResolver.ResolvedProviderPrompt::revisionId)
      .orElse(null);
    String attemptId = UUID.randomUUID().toString();
    String prompt = providerOverride
      .map(GenerationProviderOverrideResolver.ResolvedProviderPrompt::prompt)
      .orElse(basePrompt);
    mapper.insertOpeningAttempt(
      attemptId,
      adventureId,
      principal.accountId(),
      request.commandId(),
      request.expectedVersion(),
      reference.modelProfileRevisionId(),
      ephemeralRevisionId,
      reference.generationPolicyReleaseId(),
      prompt,
      traceId,
      now
    );
    quotaService.reserve(
      attemptId, principal.accountId(), adventureId, reference.quotaPlanRevisionId(),
      reference.maxTokensPerAttempt(), now
    );
    mapper.insertGenerationJob(UUID.randomUUID().toString(), attemptId, now);
    return new OpeningStart(
      attemptId,
      reference.modelProfileRevisionId(),
      prompt,
      true
    );
  }

  @Transactional
  public GenerationAttemptPayload completeOpening(
    String accountId,
    String attemptId,
    NarrativeProposalParser.NarrativeProposal proposal,
    GenerationResponse generation,
    String traceId,
    int providerRequestNo,
    String leaseOwner
  ) {
    String worldRevisionId = lockAttemptWorldRevision(accountId, attemptId);
    if (mapper.isWorldSafetyBlocked(worldRevisionId)) {
      return failBlockedCompletion(accountId, attemptId, providerRequestNo, leaseOwner);
    }
    GenerationAttemptRow attempt = mapper.findAttemptForUpdate(accountId, attemptId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (GenerationAttemptStatus.fromPersistence(attempt.status()) != GenerationAttemptStatus.STARTED) {
      return attemptPayload(accountId, attempt);
    }
    generationTransactions.assertValidLease(attemptId, leaseOwner);
    AdventureRow adventure = mapper.findOwnedAdventureForUpdate(accountId, attempt.adventureId())
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (!"DRAFT".equals(adventure.status()) || adventure.version() != attempt.expectedVersion()) {
      throw conflict(adventure);
    }

    return commitTurn(accountId, attempt, adventure, proposal, generation, traceId, "OPENING", 1, providerRequestNo);
  }

  @Transactional
  public IntentStart startIntent(
    AuthenticatedPrincipal principal,
    String adventureId,
    SubmitIntentRequest request,
    String traceId
  ) {
    assertCanPlay(principal);
    String worldRevisionId = lockAdventureWorldRevision(principal.accountId(), adventureId);
    assertWorldNotBlocked(worldRevisionId);
    AdventureRow adventure = mapper.findOwnedAdventureForUpdate(principal.accountId(), adventureId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    GenerationAttemptRow existing = mapper.findAttemptByCommand(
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
    String basePrompt = intentPrompt(
      reference, adventure, hasChoice ? request.choiceId().trim() : freeText
    );
    var providerOverride = providerOverrides.resolveAdventurePrompt(principal.accountId(), basePrompt);
    String ephemeralRevisionId = providerOverride
      .map(GenerationProviderOverrideResolver.ResolvedProviderPrompt::revisionId)
      .orElse(null);
    String attemptId = UUID.randomUUID().toString();
    String prompt = providerOverride
      .map(GenerationProviderOverrideResolver.ResolvedProviderPrompt::prompt)
      .orElse(basePrompt);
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
      ephemeralRevisionId,
      reference.generationPolicyReleaseId(),
      prompt,
      traceId,
      now
    );
    quotaService.reserve(
      attemptId, principal.accountId(), adventureId, reference.quotaPlanRevisionId(),
      reference.maxTokensPerAttempt(), now
    );
    mapper.insertGenerationJob(UUID.randomUUID().toString(), attemptId, now);
    return new IntentStart(
      attemptId,
      reference.modelProfileRevisionId(),
      prompt,
      true
    );
  }

  @Transactional
  public GenerationAttemptPayload completeIntent(
    String accountId,
    String attemptId,
    NarrativeProposalParser.NarrativeProposal proposal,
    GenerationResponse generation,
    String traceId,
    int providerRequestNo,
    String leaseOwner
  ) {
    String worldRevisionId = lockAttemptWorldRevision(accountId, attemptId);
    if (mapper.isWorldSafetyBlocked(worldRevisionId)) {
      return failBlockedCompletion(accountId, attemptId, providerRequestNo, leaseOwner);
    }
    GenerationAttemptRow attempt = mapper.findAttemptForUpdate(accountId, attemptId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (GenerationAttemptStatus.fromPersistence(attempt.status()) != GenerationAttemptStatus.STARTED) {
      return attemptPayload(accountId, attempt);
    }
    generationTransactions.assertValidLease(attemptId, leaseOwner);
    AdventureRow adventure = mapper.findOwnedAdventureForUpdate(accountId, attempt.adventureId())
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (!"ACTIVE".equals(adventure.status()) || adventure.version() != attempt.expectedVersion()) {
      throw conflict(adventure);
    }
    int turnNo = adventure.version() + 1;
    String actionType = "CHOICE".equals(attempt.kind()) ? "OPTION" : "FREE_TEXT";
    return commitTurn(accountId, attempt, adventure, proposal, generation, traceId, actionType, turnNo, providerRequestNo);
  }

  private GenerationAttemptPayload commitTurn(
    String accountId,
    GenerationAttemptRow attempt,
    AdventureRow adventure,
    NarrativeProposalParser.NarrativeProposal proposal,
    GenerationResponse generation,
    String traceId,
    String actionType,
    int turnNo,
    int providerRequestNo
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
    mapper.markProviderRequestAccepted(attempt.attemptId(), providerRequestNo, now);
    mapper.settleReservation(
      attempt.attemptId(), generation.promptTokens() + generation.completionTokens(), now
    );
    mapper.insertQuotaUsage(
      UUID.randomUUID().toString(), attempt.reservationId(), attempt.attemptId(), accountId,
      adventure.adventureId(), turnId, generation.promptTokens(), generation.completionTokens(), now
    );
    GenerationAttemptRow completed = mapper.findAttemptByCommand(
      accountId, adventure.adventureId(), attempt.commandId()
    ).orElseThrow();
    return attemptPayload(accountId, completed);
  }

  private GenerationAttemptPayload failBlockedCompletion(
    String accountId,
    String attemptId,
    int providerRequestNo,
    String leaseOwner
  ) {
    GenerationAttemptRow attempt = mapper.findAttemptForUpdate(accountId, attemptId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (GenerationAttemptStatus.fromPersistence(attempt.status()) == GenerationAttemptStatus.STARTED) {
      generationTransactions.assertValidLease(attemptId, leaseOwner);
      Instant now = clock.instant();
      mapper.markProviderRequestFailed(
        attemptId, providerRequestNo, ProviderRequestStatus.FAILED.name(), "WORLD_SAFETY_BLOCKED", now
      );
      mapper.markAttemptFailed(
        attemptId, GenerationAttemptStatus.FAILED.name(), "WORLD_SAFETY_BLOCKED",
        "The pinned World Revision is safety blocked", now
      );
      mapper.releaseReservation(attemptId, now);
      attempt = mapper.findAttempt(accountId, attemptId).orElseThrow();
    }
    return attemptPayload(accountId, attempt);
  }

  @Transactional(readOnly = true)
  public GenerationAttemptPayload attemptResult(String accountId, String attemptId) {
    GenerationAttemptRow attempt = mapper.findAttempt(accountId, attemptId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    return attemptPayload(accountId, attempt);
  }

  @Transactional(readOnly = true)
  public GenerationAttemptPayload attemptByCommand(String accountId, String adventureId, String commandId) {
    GenerationAttemptRow attempt = mapper.findAttemptByCommand(accountId, adventureId, commandId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    return attemptPayload(accountId, attempt);
  }

  @Transactional(readOnly = true)
  public GenerationAttemptPayload activeAttempt(String accountId, String adventureId) {
    GenerationAttemptRow attempt = mapper.findActiveAttempt(accountId, adventureId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    return attemptPayload(accountId, attempt);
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
    AdventureLegacyPayload legacy = mapper.findLegacyContext(row.adventureId())
      .map(context -> legacyPayload(context, row))
      .orElse(new AdventureLegacyPayload(
        1, legacyAvailable(row, null), null, null, null, null, Map.of(), List.of()
      ));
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
      legacy,
      row.createdAt(),
      row.updatedAt()
    );
  }

  private AdventureLegacyPayload legacyPayload(AdventureLegacyContextRecord context, AdventureRow adventure) {
    Map<String, Integer> bonuses = context.inheritedFactsJson() == null
      ? Map.of()
      : legacyAppliedBonuses(context.inheritedFactsJson());
    List<String> unlocks = context.inheritedFactsJson() == null
      ? List.of()
      : legacyTalentUnlocks(context.inheritedFactsJson());
    return new AdventureLegacyPayload(
      context.cycleNo(), legacyAvailable(adventure, context.successorAdventureId()),
      context.predecessorAdventureId(), context.predecessorWorldName(),
      context.successorAdventureId(), context.successorWorldName(), bonuses, unlocks
    );
  }

  private boolean legacyAvailable(AdventureRow adventure, String successorAdventureId) {
    return "FINISHED".equals(adventure.status())
      && successorAdventureId == null
      && adventureRules.parseConfig(adventure.worldManifestJson()).newGamePlus() != null
      && !mapper.isWorldSafetyBlocked(adventure.worldRevisionId());
  }

  private GenerationAttemptPayload attemptPayload(String accountId, GenerationAttemptRow attempt) {
    AdventurePayload adventure = mapper.findOwnedAdventure(accountId, attempt.adventureId())
      .map(this::payload)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    return new GenerationAttemptPayload(
      attempt.attemptId(),
      attempt.commandId(),
      attempt.kind(),
      attempt.expectedVersion(),
      attempt.status(),
      attempt.failureCode(),
      attempt.failureMessage(),
      attempt.cancellationRequestedAt(),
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

  private BusinessException worldBlocked() {
    return new BusinessException(ErrorCode.CAPABILITY_UNAVAILABLE, Map.of(
      "capability", "world-revision", "reason", "WORLD_SAFETY_BLOCKED", "retryable", false
    ));
  }

  private String lockWorldRevision(String worldRevisionId) {
    return mapper.lockWorldRevision(worldRevisionId)
      .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED));
  }

  private String lockAdventureWorldRevision(String accountId, String adventureId) {
    return mapper.lockAdventureWorldRevision(accountId, adventureId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
  }

  private String lockAttemptWorldRevision(String accountId, String attemptId) {
    return mapper.lockAttemptWorldRevision(accountId, attemptId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
  }

  private void assertWorldNotBlocked(String worldRevisionId) {
    if (mapper.isWorldSafetyBlocked(worldRevisionId)) throw worldBlocked();
  }

  private void lockWorldRevisions(String first, String second) {
    TreeSet<String> revisionIds = new TreeSet<>();
    revisionIds.add(first);
    revisionIds.add(second);
    for (String revisionId : revisionIds) {
      lockWorldRevision(revisionId);
    }
  }

  private Map<String, Integer> legacyAttributeBonuses(String factsJson) {
    return objectMapper.convertValue(
      tree(factsJson).path("cumulativeAttributeBonuses"),
      ATTRIBUTE_MAP
    );
  }

  private Map<String, Integer> legacyAppliedBonuses(String factsJson) {
    return objectMapper.convertValue(
      tree(factsJson).path("appliedAttributeBonuses"),
      ATTRIBUTE_MAP
    );
  }

  private List<String> legacyTalentUnlocks(String factsJson) {
    JsonNode node = tree(factsJson).path("unlockedTalentIds");
    if (!node.isArray()) return List.of();
    List<String> unlocks = new java.util.ArrayList<>();
    node.forEach(value -> {
      if (value.isTextual()) unlocks.add(value.textValue());
    });
    return List.copyOf(unlocks);
  }

  private String legacyRequestHash(CreateLegacySuccessorRequest request) {
    Map<String, Object> character = new LinkedHashMap<>();
    character.put("name", request.character().name().trim());
    character.put("className", request.character().className().trim());
    character.put("bio", normalized(request.character().bio()));
    character.put("age", normalized(request.character().age()));
    character.put("gender", normalized(request.character().gender()));
    character.put("personality", normalized(request.character().personality()));
    character.put("origin", normalized(request.character().origin()));
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("worldRevisionId", request.worldRevisionId().trim());
    body.put("modelProfileCode", request.modelProfileCode().trim());
    body.put("character", character);
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256")
        .digest(json(body).getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (Exception exception) {
      throw new IllegalStateException("Unable to fingerprint Legacy request", exception);
    }
  }

  private String normalized(String value) {
    if (value == null) return null;
    String normalized = value.trim();
    return normalized.isEmpty() ? null : normalized;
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
    private final boolean official;
    private final boolean owned;
    private final List<AdventureAttributeOptionPayload> attributes;
    private final List<AdventureTalentOptionPayload> talents;
    private final List<ModelProfileOptionPayload> modelProfiles = new java.util.ArrayList<>();

    private AdventureOptionAccumulator(
      String worldCode,
      String worldName,
      boolean official,
      boolean owned,
      List<AdventureAttributeOptionPayload> attributes,
      List<AdventureTalentOptionPayload> talents
    ) {
      this.worldCode = worldCode;
      this.worldName = worldName;
      this.official = official;
      this.owned = owned;
      this.attributes = attributes;
      this.talents = talents;
    }
  }
}

package com.intavern.generation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.config.GenerationGovernanceProperties;
import com.intavern.generation.persistence.GenerationGovernanceMapper;
import com.intavern.generation.persistence.GenerationPolicyReleaseRow;
import com.intavern.generation.persistence.GenerationAttemptDiagnosticsRow;
import com.intavern.generation.persistence.ModelProfileRevisionRow;
import com.intavern.generation.persistence.ProviderRequestDiagnosticsRow;
import com.intavern.generation.persistence.ProviderRouteStatsRow;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GenerationGovernanceService {

  private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() { };

  private final GenerationGovernanceMapper mapper;
  private final ObjectMapper objectMapper;
  private final Clock clock;
  private final List<String> registeredRoutes;

  public GenerationGovernanceService(
    GenerationGovernanceMapper mapper,
    ObjectMapper objectMapper,
    Clock clock,
    GenerationGovernanceProperties properties
  ) {
    this.mapper = mapper;
    this.objectMapper = objectMapper.copy().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
    this.clock = clock;
    this.registeredRoutes = properties.registeredProviderRoutes().stream()
      .map(String::trim)
      .peek(this::requireRouteCode)
      .distinct()
      .sorted()
      .toList();
  }

  @Transactional(readOnly = true)
  public Workspace workspace() {
    Map<String, ProviderRouteStatsRow> stats = mapper.listProviderRouteStats(
      clock.instant().minus(Duration.ofHours(24))
    ).stream().collect(Collectors.toMap(ProviderRouteStatsRow::routeCode, Function.identity()));
    return new Workspace(
      mapper.listModelProfileRevisions().stream().map(this::view).toList(),
      mapper.listGenerationPolicyReleases().stream().map(this::view).toList(),
      registeredRoutes.stream().map(route -> routeHealth(route, stats.get(route))).toList()
    );
  }

  @Transactional(readOnly = true)
  public List<GenerationAttemptDiagnostics> listAttemptDiagnostics(int rawLimit) {
    int limit = Math.max(1, Math.min(rawLimit, 100));
    List<GenerationAttemptDiagnosticsRow> attempts = mapper.listAttemptDiagnostics(limit);
    if (attempts.isEmpty()) return List.of();
    Map<String, List<ProviderRequestDiagnosticsRow>> requests = mapper.listProviderRequestDiagnostics(
      attempts.stream().map(GenerationAttemptDiagnosticsRow::attemptId).toList()
    ).stream().collect(Collectors.groupingBy(ProviderRequestDiagnosticsRow::attemptId));
    return attempts.stream().map(attempt -> diagnostics(
      attempt, requests.getOrDefault(attempt.attemptId(), List.of())
    )).toList();
  }

  private ProviderRouteHealth routeHealth(String routeCode, ProviderRouteStatsRow stats) {
    if (stats == null) {
      return new ProviderRouteHealth(routeCode, "UNKNOWN", 0, 0, 0, null, null, null);
    }
    String health;
    if (stats.successCount() == 0 && stats.failureCount() == 0) health = "UNKNOWN";
    else if (stats.successCount() == 0 && stats.failureCount() > 0) health = "UNHEALTHY";
    else if (stats.failureCount() > stats.successCount()) health = "DEGRADED";
    else health = "HEALTHY";
    return new ProviderRouteHealth(
      routeCode, health, stats.recentRequestCount(), stats.successCount(), stats.failureCount(),
      stats.lastStatus(), stats.lastProviderModel(), stats.lastUsedAt()
    );
  }

  private GenerationAttemptDiagnostics diagnostics(
    GenerationAttemptDiagnosticsRow attempt,
    List<ProviderRequestDiagnosticsRow> requests
  ) {
    Long durationMs = attempt.completedAt() == null
      ? null
      : Duration.between(attempt.createdAt(), attempt.completedAt()).toMillis();
    return new GenerationAttemptDiagnostics(
      attempt.attemptId(), attempt.adventureId(), attempt.accountId(), attempt.commandId(),
      attempt.kind(), attempt.status(), attempt.expectedVersion(), attempt.modelProfileRevisionId(),
      attempt.generationPolicyReleaseId(), attempt.providerModel(), attempt.promptTokens(),
      attempt.completionTokens(), attempt.failureCode(), attempt.providerRequestCount(),
      attempt.cancellationRequestedAt(), attempt.cancelledAt(), attempt.requestTraceId(),
      attempt.createdAt(), attempt.completedAt(), durationMs,
      new JobDiagnostics(attempt.jobStatus(), attempt.deliveryCount(), attempt.lastErrorCode()),
      new QuotaDiagnostics(
        attempt.reservationStatus(), attempt.reservedTokens(), attempt.settledTokens(),
        attempt.reservationExpiresAt(), attempt.settledAt(), attempt.releasedAt(),
        attempt.usageTurnUnits(), attempt.usagePromptTokens(), attempt.usageCompletionTokens(),
        attempt.usageOccurredAt()
      ),
      requests.stream().map(request -> new ProviderRequestDiagnostics(
        request.requestNo(), request.modelProfileRevisionId(), request.providerRouteCode(),
        request.status(), request.providerModel(), request.promptTokens(), request.completionTokens(),
        request.failureCode(), request.startedAt(), request.responseReceivedAt(), request.completedAt(),
        request.updatedAt(), request.completedAt() == null ? null
          : Duration.between(request.startedAt(), request.completedAt()).toMillis()
      )).toList()
    );
  }

  @Transactional
  public GenerationPolicyReleaseView createGenerationPolicyDraft(
    String rawPolicyCode,
    CreateGenerationPolicyCommand command,
    String actorAccountId,
    String requestId
  ) {
    String policyCode = configurationCode(rawPolicyCode);
    String policyName = requireText(command.policyName(), 1, 100);
    String worldSchemaVersion = requireText(command.worldSchemaVersion(), 1, 100);
    String outputContract = stableCode(command.outputContract());
    String cleanReason = reason(command.reason());
    JsonNode rules = policyRules(command.rules());
    validateGenerationPolicyRuleShape(rules);
    Instant now = clock.instant();
    mapper.insertGenerationPolicyIfAbsent(UUID.randomUUID().toString(), policyCode, policyName, now);
    String policyId = mapper.lockGenerationPolicyByCode(policyCode);
    if (policyId == null) throw new BusinessException(ErrorCode.NOT_FOUND);
    int releaseNo = mapper.nextGenerationPolicyReleaseNo(policyId);
    String releaseId = policyId + "-r" + releaseNo;
    Map<String, Object> content = new LinkedHashMap<>();
    content.put("worldSchemaVersion", worldSchemaVersion);
    content.put("outputContract", outputContract);
    content.put("rules", command.rules());
    try {
      mapper.insertGenerationPolicyRelease(
        releaseId, policyId, releaseNo, worldSchemaVersion, outputContract,
        json(command.rules()), "sha256:" + sha256(json(content)), now
      );
    } catch (DataIntegrityViolationException exception) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    auditPolicy(actorAccountId, "GENERATION_POLICY_RELEASE_CREATED", releaseId, requestId,
      cleanReason, "DRAFT", Map.of("policyCode", policyCode, "releaseNo", releaseNo), now);
    return view(requireGenerationPolicyRelease(releaseId));
  }

  @Transactional
  public GenerationPolicyReleaseView validateGenerationPolicy(
    String releaseId,
    String rawReason,
    String actorAccountId,
    String requestId
  ) {
    GenerationPolicyReleaseRow release = requireGenerationPolicyRelease(releaseId);
    JsonNode rules = parseJson(release.rulesJson());
    if (!isValidGenerationPolicyRuleShape(rules)
      || mapper.countWorldRevisionsBySchemaVersion(release.worldSchemaVersion()) == 0
      || mapper.countModelProfileRevisionsByOutputContract(release.outputContract()) == 0) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    transitionGenerationPolicy(release, "DRAFT", "VALIDATED", "GENERATION_POLICY_RELEASE_VALIDATED",
      rawReason, actorAccountId, requestId);
    return view(requireGenerationPolicyRelease(releaseId));
  }

  @Transactional
  public GenerationPolicyReleaseView activateGenerationPolicy(
    String releaseId,
    String rawReason,
    String actorAccountId,
    String requestId,
    boolean mayRetireActiveSibling
  ) {
    return publishGenerationPolicy(
      releaseId, "VALIDATED", "GENERATION_POLICY_RELEASE_ACTIVATED", rawReason,
      actorAccountId, requestId, mayRetireActiveSibling
    );
  }

  @Transactional
  public GenerationPolicyReleaseView reactivateGenerationPolicy(
    String releaseId,
    String rawReason,
    String actorAccountId,
    String requestId,
    boolean mayRetireActiveSibling
  ) {
    return publishGenerationPolicy(
      releaseId, "RETIRED", "GENERATION_POLICY_RELEASE_REACTIVATED", rawReason,
      actorAccountId, requestId, mayRetireActiveSibling
    );
  }

  @Transactional
  public GenerationPolicyReleaseView retireGenerationPolicy(
    String releaseId,
    String rawReason,
    String actorAccountId,
    String requestId
  ) {
    if (mapper.lockGenerationPolicyForRelease(releaseId) == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    GenerationPolicyReleaseRow release = requireGenerationPolicyRelease(releaseId);
    transitionGenerationPolicy(release, "ACTIVE", "RETIRED", "GENERATION_POLICY_RELEASE_RETIRED",
      rawReason, actorAccountId, requestId);
    return view(requireGenerationPolicyRelease(releaseId));
  }

  private GenerationPolicyReleaseView publishGenerationPolicy(
    String releaseId,
    String expected,
    String action,
    String rawReason,
    String actorAccountId,
    String requestId,
    boolean mayRetireActiveSibling
  ) {
    String policyId = mapper.lockGenerationPolicyForRelease(releaseId);
    if (policyId == null) throw new BusinessException(ErrorCode.NOT_FOUND);
    GenerationPolicyReleaseRow release = requireGenerationPolicyRelease(releaseId);
    if (!expected.equals(release.lifecycle())) throw new BusinessException(ErrorCode.CONFLICT);
    GenerationPolicyReleaseRow active = mapper.findActiveGenerationPolicySibling(policyId, releaseId);
    Instant now = clock.instant();
    String cleanReason = reason(rawReason);
    if (active != null) {
      if (!mayRetireActiveSibling) throw new BusinessException(ErrorCode.FORBIDDEN);
      if (mapper.transitionGenerationPolicyRelease(active.releaseId(), "ACTIVE", "RETIRED", now) != 1) {
        throw new BusinessException(ErrorCode.CONFLICT);
      }
      auditPolicy(actorAccountId, "GENERATION_POLICY_RELEASE_RETIRED", active.releaseId(), requestId,
        cleanReason, "RETIRED", Map.of("replacedBy", releaseId), now);
    }
    if (mapper.transitionGenerationPolicyRelease(releaseId, expected, "ACTIVE", now) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    auditPolicy(actorAccountId, action, releaseId, requestId, cleanReason, "ACTIVE",
      Map.of("policyCode", release.policyCode(), "from", expected), now);
    return view(requireGenerationPolicyRelease(releaseId));
  }

  private void transitionGenerationPolicy(
    GenerationPolicyReleaseRow release,
    String expected,
    String next,
    String action,
    String rawReason,
    String actorAccountId,
    String requestId
  ) {
    if (!expected.equals(release.lifecycle())) throw new BusinessException(ErrorCode.CONFLICT);
    Instant now = clock.instant();
    if (mapper.transitionGenerationPolicyRelease(release.releaseId(), expected, next, now) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    auditPolicy(actorAccountId, action, release.releaseId(), requestId, reason(rawReason), next,
      Map.of("policyCode", release.policyCode(), "from", expected), now);
  }

  private GenerationPolicyReleaseRow requireGenerationPolicyRelease(String releaseId) {
    GenerationPolicyReleaseRow release = mapper.findGenerationPolicyRelease(releaseId);
    if (release == null) throw new BusinessException(ErrorCode.NOT_FOUND);
    return release;
  }

  private GenerationPolicyReleaseView view(GenerationPolicyReleaseRow release) {
    return new GenerationPolicyReleaseView(
      release.releaseId(), release.policyCode(), release.policyName(), release.releaseNo(),
      release.lifecycle(), release.worldSchemaVersion(), release.outputContract(),
      parsePolicyRules(release.rulesJson()), release.contentHash(), release.validatedAt(), release.activatedAt(),
      release.retiredAt(), release.createdAt(), release.updatedAt()
    );
  }

  @Transactional
  public ModelProfileRevisionView createModelProfileDraft(
    String rawProfileCode,
    CreateModelProfileCommand command,
    String actorAccountId,
    String requestId
  ) {
    String profileCode = configurationCode(rawProfileCode);
    String profileName = requireText(command.profileName(), 1, 100);
    String capabilityTier = stableCode(command.capabilityTier());
    String outputContract = stableCode(command.outputContract());
    String cleanReason = reason(command.reason());
    validateRouteShape(command.providerRouteCodes());
    if (command.maxTokensPerAttempt() <= 0) throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    Instant now = clock.instant();
    mapper.insertModelProfileIfAbsent(UUID.randomUUID().toString(), profileCode, profileName, now);
    String profileId = mapper.lockModelProfileByCode(profileCode);
    if (profileId == null) throw new BusinessException(ErrorCode.NOT_FOUND);
    int revisionNo = mapper.nextModelProfileRevisionNo(profileId);
    String revisionId = profileId + "-r" + revisionNo;
    Map<String, Object> content = new LinkedHashMap<>();
    content.put("profileKind", "DEPLOYMENT_REGISTERED");
    content.put("capabilityTier", capabilityTier);
    content.put("outputContract", outputContract);
    content.put("providerRouteCodes", command.providerRouteCodes());
    content.put("maxTokensPerAttempt", command.maxTokensPerAttempt());
    try {
      mapper.insertModelProfileRevision(
        revisionId, profileId, revisionNo, capabilityTier, outputContract,
        json(command.providerRouteCodes()), command.maxTokensPerAttempt(),
        "sha256:" + sha256(json(content)), now
      );
    } catch (DataIntegrityViolationException exception) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    audit(actorAccountId, "MODEL_PROFILE_REVISION_CREATED", revisionId, requestId,
      cleanReason, "DRAFT", Map.of("profileCode", profileCode, "revisionNo", revisionNo), now);
    return view(requireModelProfileRevision(revisionId));
  }

  @Transactional
  public ModelProfileRevisionView validateModelProfile(
    String revisionId,
    String rawReason,
    String actorAccountId,
    String requestId
  ) {
    ModelProfileRevisionRow revision = requireModelProfileRevision(revisionId);
    List<String> routes = parseStrings(revision.providerRouteCodesJson());
    if (!"DEPLOYMENT_REGISTERED".equals(revision.profileKind())
      || revision.maxTokensPerAttempt() <= 0
      || routes.isEmpty()
      || !registeredRoutes.containsAll(routes)) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    transitionModelProfile(revision, "DRAFT", "VALIDATED", "MODEL_PROFILE_REVISION_VALIDATED",
      rawReason, actorAccountId, requestId);
    return view(requireModelProfileRevision(revisionId));
  }

  @Transactional
  public ModelProfileRevisionView activateModelProfile(
    String revisionId,
    String rawReason,
    String actorAccountId,
    String requestId,
    boolean mayRetireActiveSibling
  ) {
    return publishModelProfile(
      revisionId, "VALIDATED", "MODEL_PROFILE_REVISION_ACTIVATED", rawReason,
      actorAccountId, requestId, mayRetireActiveSibling
    );
  }

  @Transactional
  public ModelProfileRevisionView reactivateModelProfile(
    String revisionId,
    String rawReason,
    String actorAccountId,
    String requestId,
    boolean mayRetireActiveSibling
  ) {
    return publishModelProfile(
      revisionId, "RETIRED", "MODEL_PROFILE_REVISION_REACTIVATED", rawReason,
      actorAccountId, requestId, mayRetireActiveSibling
    );
  }

  @Transactional
  public ModelProfileRevisionView retireModelProfile(
    String revisionId,
    String rawReason,
    String actorAccountId,
    String requestId
  ) {
    if (mapper.lockModelProfileForRevision(revisionId) == null) throw new BusinessException(ErrorCode.NOT_FOUND);
    ModelProfileRevisionRow revision = requireModelProfileRevision(revisionId);
    transitionModelProfile(revision, "ACTIVE", "RETIRED", "MODEL_PROFILE_REVISION_RETIRED",
      rawReason, actorAccountId, requestId);
    return view(requireModelProfileRevision(revisionId));
  }

  private ModelProfileRevisionView publishModelProfile(
    String revisionId,
    String expected,
    String action,
    String rawReason,
    String actorAccountId,
    String requestId,
    boolean mayRetireActiveSibling
  ) {
    String profileId = mapper.lockModelProfileForRevision(revisionId);
    if (profileId == null) throw new BusinessException(ErrorCode.NOT_FOUND);
    ModelProfileRevisionRow revision = requireModelProfileRevision(revisionId);
    if (!expected.equals(revision.lifecycle())) throw new BusinessException(ErrorCode.CONFLICT);
    ModelProfileRevisionRow active = mapper.findActiveModelProfileSibling(profileId, revisionId);
    Instant now = clock.instant();
    String cleanReason = reason(rawReason);
    if (active != null) {
      if (!mayRetireActiveSibling) throw new BusinessException(ErrorCode.FORBIDDEN);
      if (mapper.transitionModelProfileRevision(active.revisionId(), "ACTIVE", "RETIRED", now) != 1) {
        throw new BusinessException(ErrorCode.CONFLICT);
      }
      audit(actorAccountId, "MODEL_PROFILE_REVISION_RETIRED", active.revisionId(), requestId,
        cleanReason, "RETIRED", Map.of("replacedBy", revisionId), now);
    }
    if (mapper.transitionModelProfileRevision(revisionId, expected, "ACTIVE", now) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    audit(actorAccountId, action, revisionId, requestId, cleanReason, "ACTIVE",
      Map.of("profileCode", revision.profileCode(), "from", expected), now);
    return view(requireModelProfileRevision(revisionId));
  }

  private void transitionModelProfile(
    ModelProfileRevisionRow revision,
    String expected,
    String next,
    String action,
    String rawReason,
    String actorAccountId,
    String requestId
  ) {
    if (!expected.equals(revision.lifecycle())) throw new BusinessException(ErrorCode.CONFLICT);
    Instant now = clock.instant();
    if (mapper.transitionModelProfileRevision(revision.revisionId(), expected, next, now) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    audit(actorAccountId, action, revision.revisionId(), requestId, reason(rawReason), next,
      Map.of("profileCode", revision.profileCode(), "from", expected), now);
  }

  private ModelProfileRevisionRow requireModelProfileRevision(String revisionId) {
    ModelProfileRevisionRow revision = mapper.findModelProfileRevision(revisionId);
    if (revision == null) throw new BusinessException(ErrorCode.NOT_FOUND);
    return revision;
  }

  private ModelProfileRevisionView view(ModelProfileRevisionRow revision) {
    return new ModelProfileRevisionView(
      revision.revisionId(), revision.profileCode(), revision.profileName(), revision.revisionNo(),
      revision.lifecycle(), revision.profileKind(), revision.capabilityTier(), revision.outputContract(),
      parseStrings(revision.providerRouteCodesJson()), revision.maxTokensPerAttempt(), revision.contentHash(),
      revision.validatedAt(), revision.activatedAt(), revision.retiredAt(), revision.createdAt(), revision.updatedAt()
    );
  }

  private void validateRouteShape(List<String> routes) {
    if (routes == null || routes.isEmpty() || routes.size() > 2 || new HashSet<>(routes).size() != routes.size()) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    routes.forEach(this::requireRouteCode);
  }

  private String configurationCode(String value) {
    String normalized = value == null ? "" : value.trim().toUpperCase(java.util.Locale.ROOT);
    if (!normalized.matches("[A-Z0-9][A-Z0-9._-]{0,63}")) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    return normalized;
  }

  private String stableCode(String value) {
    String normalized = value == null ? "" : value.trim();
    if (!normalized.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,99}")) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    return normalized;
  }

  private String requireText(String value, int min, int max) {
    String normalized = value == null ? "" : value.trim();
    if (normalized.length() < min || normalized.length() > max) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    return normalized;
  }

  private String reason(String value) {
    return requireText(value, 1, 500);
  }

  private JsonNode policyRules(GenerationPolicyRules rules) {
    try {
      return objectMapper.valueToTree(rules);
    } catch (IllegalArgumentException exception) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
  }

  private void validateGenerationPolicyRuleShape(JsonNode rules) {
    if (!isValidGenerationPolicyRuleShape(rules)) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
  }

  private boolean isValidGenerationPolicyRuleShape(JsonNode rules) {
    if (rules == null || !rules.isObject()
      || rules.size() != 2
      || !rules.has("maxProviderRequests")
      || !rules.has("requiresStructuredOutput")) {
      return false;
    }
    JsonNode maxProviderRequests = rules.get("maxProviderRequests");
    JsonNode requiresStructuredOutput = rules.get("requiresStructuredOutput");
    return maxProviderRequests != null
      && maxProviderRequests.isIntegralNumber()
      && maxProviderRequests.asInt() >= 1
      && maxProviderRequests.asInt() <= 2
      && requiresStructuredOutput != null
      && requiresStructuredOutput.isBoolean()
      && requiresStructuredOutput.asBoolean();
  }

  private List<String> parseStrings(String value) {
    try {
      return objectMapper.readValue(value, STRING_LIST);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Invalid Model Profile route list", exception);
    }
  }

  private JsonNode parseJson(String value) {
    try {
      return objectMapper.readTree(value);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Invalid Generation Policy rules", exception);
    }
  }

  private GenerationPolicyRules parsePolicyRules(String value) {
    try {
      return objectMapper.readValue(value, GenerationPolicyRules.class);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Invalid Generation Policy rules", exception);
    }
  }

  private String json(Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Unable to serialize Generation Governance data", exception);
    }
  }

  private String sha256(String value) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
        .digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 is unavailable", exception);
    }
  }

  private void audit(
    String actorAccountId,
    String action,
    String targetId,
    String requestId,
    String reason,
    String outcome,
    Map<String, Object> facts,
    Instant createdAt
  ) {
    Map<String, Object> detail = new LinkedHashMap<>(facts);
    detail.put("reason", reason);
    detail.put("outcome", outcome);
    mapper.insertAudit(
      UUID.randomUUID().toString(), actorAccountId, action, "MODEL_PROFILE_REVISION", targetId,
      requestId, json(detail), createdAt
    );
  }

  private void auditPolicy(
    String actorAccountId,
    String action,
    String targetId,
    String requestId,
    String reason,
    String outcome,
    Map<String, Object> facts,
    Instant createdAt
  ) {
    Map<String, Object> detail = new LinkedHashMap<>(facts);
    detail.put("reason", reason);
    detail.put("outcome", outcome);
    mapper.insertAudit(
      UUID.randomUUID().toString(), actorAccountId, action, "GENERATION_POLICY_RELEASE", targetId,
      requestId, json(detail), createdAt
    );
  }

  private void requireRouteCode(String value) {
    if (!value.matches("[a-z0-9][a-z0-9._-]{0,63}")) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
  }

  public record Workspace(
    List<ModelProfileRevisionView> modelProfileRevisions,
    List<GenerationPolicyReleaseView> generationPolicyReleases,
    List<ProviderRouteHealth> providerRoutes
  ) {
  }

  public record CreateModelProfileCommand(
    String profileName,
    String capabilityTier,
    String outputContract,
    List<String> providerRouteCodes,
    int maxTokensPerAttempt,
    String reason
  ) {
  }

  public record ModelProfileRevisionView(
    String revisionId,
    String profileCode,
    String profileName,
    int revisionNo,
    String lifecycle,
    String profileKind,
    String capabilityTier,
    String outputContract,
    List<String> providerRouteCodes,
    int maxTokensPerAttempt,
    String contentHash,
    Instant validatedAt,
    Instant activatedAt,
    Instant retiredAt,
    Instant createdAt,
    Instant updatedAt
  ) {
  }

  public record CreateGenerationPolicyCommand(
    String policyName,
    String worldSchemaVersion,
    String outputContract,
    GenerationPolicyRules rules,
    String reason
  ) {
  }

  public record GenerationPolicyReleaseView(
    String releaseId,
    String policyCode,
    String policyName,
    int releaseNo,
    String lifecycle,
    String worldSchemaVersion,
    String outputContract,
    GenerationPolicyRules rules,
    String contentHash,
    Instant validatedAt,
    Instant activatedAt,
    Instant retiredAt,
    Instant createdAt,
    Instant updatedAt
  ) {
  }

  public record ProviderRouteHealth(
    String routeCode,
    String health,
    long recentRequestCount,
    long successCount,
    long failureCount,
    String lastStatus,
    String lastProviderModel,
    Instant lastUsedAt
  ) {
  }

  public record GenerationAttemptDiagnostics(
    String attemptId,
    String adventureId,
    String accountId,
    String commandId,
    String kind,
    String status,
    int expectedVersion,
    String modelProfileRevisionId,
    String generationPolicyReleaseId,
    String providerModel,
    Integer promptTokens,
    Integer completionTokens,
    String failureCode,
    int providerRequestCount,
    Instant cancellationRequestedAt,
    Instant cancelledAt,
    String requestTraceId,
    Instant createdAt,
    Instant completedAt,
    Long durationMs,
    JobDiagnostics job,
    QuotaDiagnostics quota,
    List<ProviderRequestDiagnostics> providerRequests
  ) {
  }

  public record JobDiagnostics(String status, int deliveryCount, String lastErrorCode) {
  }

  public record QuotaDiagnostics(
    String reservationStatus,
    int reservedTokens,
    Integer settledTokens,
    Instant expiresAt,
    Instant settledAt,
    Instant releasedAt,
    Integer usageTurnUnits,
    Integer usagePromptTokens,
    Integer usageCompletionTokens,
    Instant usageOccurredAt
  ) {
  }

  public record ProviderRequestDiagnostics(
    int requestNo,
    String modelProfileRevisionId,
    String providerRouteCode,
    String status,
    String providerModel,
    Integer promptTokens,
    Integer completionTokens,
    String failureCode,
    Instant startedAt,
    Instant responseReceivedAt,
    Instant completedAt,
    Instant updatedAt,
    Long durationMs
  ) {
  }
}

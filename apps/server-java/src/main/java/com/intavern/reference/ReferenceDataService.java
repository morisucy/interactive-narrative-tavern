package com.intavern.reference;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.adventure.AdventureRules;
import com.intavern.generation.GenerationPolicyRules;
import com.intavern.reference.persistence.ActiveGenerationPolicyReleaseRecord;
import com.intavern.reference.persistence.ActiveModelProfileRevisionRecord;
import com.intavern.reference.persistence.ActiveQuotaPlanRevisionRecord;
import com.intavern.reference.persistence.ActiveWorldRevisionRecord;
import com.intavern.reference.persistence.ConfigurationRevisionRecord;
import com.intavern.reference.persistence.ConfigurationValidationRecord;
import com.intavern.reference.persistence.ReferenceDataMapper;
import com.intavern.world.WorldSafetyAssessor;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReferenceDataService {

  private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() { };

  private final ReferenceDataMapper mapper;
  private final ObjectMapper objectMapper;
  private final Clock clock;
  private final OfficialWorldManifestValidator worldManifestValidator;
  private final WorldSafetyAssessor worldSafetyAssessor;
  private final AdventureRules adventureRules;

  public ReferenceDataService(
    ReferenceDataMapper mapper,
    ObjectMapper objectMapper,
    Clock clock,
    OfficialWorldManifestValidator worldManifestValidator,
    WorldSafetyAssessor worldSafetyAssessor,
    AdventureRules adventureRules
  ) {
    this.mapper = mapper;
    this.objectMapper = objectMapper.copy().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
    this.clock = clock;
    this.worldManifestValidator = worldManifestValidator;
    this.worldSafetyAssessor = worldSafetyAssessor;
    this.adventureRules = adventureRules;
  }

  public List<ConfigurationRevisionRecord> listRevisions() {
    return mapper.listRevisions();
  }

  public ConfigurationRevisionDetail inspect(ConfigurationKind kind, String id) {
    ConfigurationRevisionRecord revision = requireRevision(kind, id);
    ConfigurationValidationRecord content = mapper.findValidationRecord(kind.name(), id)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    return new ConfigurationRevisionDetail(revision, parseJson(content.detailsJson()));
  }

  @Transactional
  public ConfigurationRevisionRecord validate(
    ConfigurationKind kind,
    String id,
    String operatorAccountId,
    String requestId
  ) {
    ConfigurationRevisionRecord revision = requireRevision(kind, id);
    ConfigurationLifecycle next;
    try {
      next = revision.lifecycle().validate();
    } catch (IllegalStateException exception) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    validateSemantics(kind, id);
    transition(kind, revision, next, operatorAccountId, requestId);
    return requireRevision(kind, id);
  }

  @Transactional
  public ConfigurationRevisionRecord activate(
    ConfigurationKind kind,
    String id,
    String operatorAccountId,
    String requestId
  ) {
    ConfigurationRevisionRecord revision = requireRevision(kind, id);
    ConfigurationLifecycle next;
    try {
      next = revision.lifecycle().activate();
    } catch (IllegalStateException exception) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    mapper.listRevisions().stream()
      .filter(candidate -> candidate.kind().equals(kind.name()))
      .filter(candidate -> candidate.rootCode().equals(revision.rootCode()))
      .filter(candidate -> candidate.lifecycle() == ConfigurationLifecycle.ACTIVE)
      .filter(candidate -> !candidate.id().equals(revision.id()))
      .findFirst()
      .ifPresent(sibling -> transition(
        kind,
        sibling,
        ConfigurationLifecycle.RETIRED,
        operatorAccountId,
        requestId
      ));
    transition(kind, revision, next, operatorAccountId, requestId);
    return requireRevision(kind, id);
  }

  @Transactional
  public ConfigurationRevisionRecord retire(
    ConfigurationKind kind,
    String id,
    String operatorAccountId,
    String requestId
  ) {
    ConfigurationRevisionRecord revision = requireRevision(kind, id);
    ConfigurationLifecycle next;
    try {
      next = revision.lifecycle().retire();
    } catch (IllegalStateException exception) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    transition(kind, revision, next, operatorAccountId, requestId);
    return requireRevision(kind, id);
  }

  @Transactional
  public ConfigurationRevisionRecord importOfficialWorld(JsonNode manifest) {
    OfficialWorldManifest metadata = validateManifest(manifest);
    String canonicalManifest = canonicalJson(manifest);
    String hash = "sha256:" + sha256(canonicalManifest);
    String worldId = "world-" + metadata.worldCode().toLowerCase();
    String revisionId = worldId + "-r" + metadata.revisionNo();
    Instant now = clock.instant();
    mapper.upsertOfficialWorld(worldId, metadata.worldCode(), metadata.worldName(), now);
    var existing = mapper.findWorldRevision(worldId, metadata.revisionNo());
    ConfigurationRevisionRecord imported;
    if (existing.isPresent()) {
      if (!existing.orElseThrow().contentHash().equals(hash)) {
        throw new IllegalStateException(
          "Official World revision " + metadata.worldCode() + ":" + metadata.revisionNo()
            + " changed content without a new revision number"
        );
      }
      imported = existing.orElseThrow();
    } else {
      mapper.insertWorldRevision(
        revisionId,
        worldId,
        metadata.revisionNo(),
        metadata.schemaVersion(),
        hash,
        canonicalManifest,
        now
      );
      imported = validate(
        ConfigurationKind.WORLD_REVISION,
        revisionId,
        null,
        "official-world-import"
      );
    }
    WorldSafetyAssessor.Assessment assessment = worldSafetyAssessor.assess(manifest);
    mapper.upsertOfficialSafetyAssessment(
      revisionId, assessment.status(), json(assessment.reasonCodes()), now
    );
    if ("PASSED".equals(assessment.status())) {
      mapper.ensureOfficialPublicationApproval(revisionId, now);
    }
    return imported;
  }

  public ActiveReferenceDataBundle resolveActiveBundle(
    String worldCode,
    String modelProfileCode,
    String quotaPlanCode
  ) {
    ActiveWorldRevisionRecord world = mapper.findActiveWorld(worldCode)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    ActiveModelProfileRevisionRecord model = mapper.findActiveModelProfile(modelProfileCode)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    ActiveGenerationPolicyReleaseRecord policy = mapper.findCompatibleActivePolicy(
      world.schemaVersion(),
      model.outputContract()
    ).orElseThrow(() -> new BusinessException(ErrorCode.CONFLICT));
    ActiveQuotaPlanRevisionRecord quota = mapper.findActiveQuotaPlan(quotaPlanCode)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    List<String> eligibleProfiles = parseStringList(quota.eligibleModelProfileCodesJson());
    if (!eligibleProfiles.contains(modelProfileCode)) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
    return new ActiveReferenceDataBundle(
      new ActiveWorld(world.worldCode(), world.worldName(), world.revisionId(), world.revisionNo(), world.schemaVersion(), world.contentHash()),
      new ActiveModelProfile(
        model.modelProfileCode(),
        model.modelProfileName(),
        model.revisionId(),
        model.revisionNo(),
        model.profileKind(),
        model.capabilityTier(),
        model.outputContract(),
        parseStringList(model.providerRouteCodesJson()),
        model.contentHash()
      ),
      new ActiveGenerationPolicy(
        policy.generationPolicyCode(),
        policy.generationPolicyName(),
        policy.releaseId(),
        policy.releaseNo(),
        policy.worldSchemaVersion(),
        policy.outputContract(),
        parsePolicyRules(policy.rulesJson()),
        policy.contentHash()
      ),
      new ActiveQuotaPlan(
        quota.quotaPlanCode(),
        quota.quotaPlanName(),
        quota.revisionId(),
        quota.revisionNo(),
        quota.dailyTurnLimit(),
        quota.dailyTokenLimit(),
        quota.maxCharacterCount(),
        quota.maxActiveAdventureCount(),
        quota.canUploadCustomWorld(),
        eligibleProfiles,
        quota.contentHash()
      )
    );
  }

  private ConfigurationRevisionRecord requireRevision(ConfigurationKind kind, String id) {
    return mapper.findRevision(kind.name(), id)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
  }

  private void validateSemantics(ConfigurationKind kind, String id) {
    ConfigurationValidationRecord record = mapper.findValidationRecord(kind.name(), id)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    JsonNode details = parseJson(record.detailsJson());
    try {
      switch (kind) {
        case WORLD_REVISION -> validateWorld(record, details);
        case MODEL_PROFILE_REVISION -> validateModelProfile(details);
        case GENERATION_POLICY_RELEASE -> validateGenerationPolicy(details);
        case QUOTA_PLAN_REVISION -> validateQuotaPlan(id, details);
      }
    } catch (IllegalStateException exception) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
  }

  private void validateWorld(ConfigurationValidationRecord record, JsonNode details) {
    worldManifestValidator.validate(details);
    adventureRules.parseConfig(details);
    if (!record.rootCode().equals(requiredText(details, "worldCode"))) {
      throw new IllegalStateException("World code does not match its manifest");
    }
  }

  private void validateModelProfile(JsonNode details) {
    if (!"DEPLOYMENT_REGISTERED".equals(requiredText(details, "profileKind"))) {
      throw new IllegalStateException("Persistent Model Profiles must use deployment-registered routes");
    }
    requireConfigurationCode(requiredText(details, "capabilityTier"));
    requireConfigurationCode(requiredText(details, "outputContract"));
    List<String> routes = requireStringArray(details, "providerRouteCodes");
    if (routes.isEmpty()) {
      throw new IllegalStateException("Model Profile requires at least one Provider Route");
    }
    routes.forEach(this::requireRouteCode);
  }

  private void validateGenerationPolicy(JsonNode details) {
    String schemaVersion = requiredText(details, "worldSchemaVersion");
    String outputContract = requiredText(details, "outputContract");
    JsonNode rules = details.path("rules");
    if (!rules.isObject()
      || rules.size() != 2
      || !rules.has("maxProviderRequests")
      || !rules.has("requiresStructuredOutput")
      || !rules.path("maxProviderRequests").isIntegralNumber()
      || rules.path("maxProviderRequests").asInt(0) < 1
      || rules.path("maxProviderRequests").asInt(0) > 2
      || !rules.path("requiresStructuredOutput").isBoolean()
      || !rules.path("requiresStructuredOutput").asBoolean()
      || mapper.countWorldRevisionsBySchemaVersion(schemaVersion) == 0
      || mapper.countModelProfileRevisionsByOutputContract(outputContract) == 0) {
      throw new IllegalStateException("Generation Policy is invalid or incompatible");
    }
  }

  private void validateQuotaPlan(String revisionId, JsonNode details) {
    for (String field : List.of(
      "dailyTurnLimit",
      "dailyTokenLimit",
      "maxCharacterCount",
      "maxActiveAdventureCount"
    )) {
      if (!details.path(field).isIntegralNumber() || details.path(field).asInt() <= 0) {
        throw new IllegalStateException("Quota limit must be positive: " + field);
      }
    }
    List<String> profiles = requireStringArray(details, "eligibleModelProfileCodes");
    profiles.forEach(this::requireConfigurationCode);
    if (profiles.isEmpty() || mapper.countModelProfilesByCodes(profiles) != profiles.size()) {
      throw new IllegalStateException("Quota Plan contains an unknown Model Profile");
    }
    if (mapper.countRequiredQuotaLimits(revisionId) != 3) {
      throw new IllegalStateException("Quota Plan must define generation, token, and concurrent limits");
    }
  }

  private List<String> requireStringArray(JsonNode details, String field) {
    JsonNode value = details.path(field);
    if (!value.isArray()) {
      throw new IllegalStateException(field + " must be an array");
    }
    List<String> values = new java.util.ArrayList<>();
    value.forEach(item -> {
      if (!item.isTextual() || item.asText().isBlank()) {
        throw new IllegalStateException(field + " contains an invalid value");
      }
      values.add(item.asText());
    });
    Set<String> distinct = new HashSet<>(values);
    if (distinct.size() != values.size()) {
      throw new IllegalStateException(field + " contains duplicate values");
    }
    return List.copyOf(values);
  }

  private void requireConfigurationCode(String value) {
    if (!value.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")) {
      throw new IllegalStateException("Invalid configuration code");
    }
  }

  private void requireRouteCode(String value) {
    if (!value.matches("[a-z0-9][a-z0-9._-]{0,63}")) {
      throw new IllegalStateException("Invalid deployment Provider Route code");
    }
  }

  private JsonNode parseJson(String value) {
    try {
      return objectMapper.readTree(value);
    } catch (JsonProcessingException exception) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
  }

  private void transition(
    ConfigurationKind kind,
    ConfigurationRevisionRecord revision,
    ConfigurationLifecycle next,
    String operatorAccountId,
    String requestId
  ) {
    Instant now = clock.instant();
    if (mapper.updateLifecycle(kind.name(), revision.id(), revision.lifecycle().name(), next.name(), now) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    mapper.insertAudit(
      UUID.randomUUID().toString(),
      operatorAccountId,
      "REFERENCE_CONFIGURATION_" + next.name(),
      kind.name(),
      revision.id(),
      requestId,
      json(Map.of(
        "rootCode", revision.rootCode(),
        "from", revision.lifecycle().name(),
        "to", next.name()
      )),
      now
    );
  }

  private OfficialWorldManifest validateManifest(JsonNode manifest) {
    worldManifestValidator.validate(manifest);
    String worldCode = requiredText(manifest, "worldCode");
    String worldName = requiredText(manifest, "worldName");
    String schemaVersion = requiredText(manifest, "schemaVersion");
    int revisionNo = manifest.path("revisionNo").asInt(0);
    return new OfficialWorldManifest(
      worldCode,
      worldName,
      revisionNo,
      schemaVersion
    );
  }

  private String requiredText(JsonNode manifest, String field) {
    String value = manifest.path(field).asText("").trim();
    if (value.isEmpty()) {
      throw new IllegalStateException("Official World manifest requires " + field);
    }
    return value;
  }

  private String canonicalJson(JsonNode node) {
    try {
      return objectMapper.writeValueAsString(sort(node));
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Unable to canonicalize official World manifest", exception);
    }
  }

  private JsonNode sort(JsonNode node) {
    if (node.isObject()) {
      ObjectNode sorted = objectMapper.createObjectNode();
      new TreeSet<>(node.properties().stream().map(Map.Entry::getKey).toList())
        .forEach(key -> sorted.set(key, sort(node.get(key))));
      return sorted;
    }
    if (node.isArray()) {
      ArrayNode sorted = objectMapper.createArrayNode();
      node.forEach(item -> sorted.add(sort(item)));
      return sorted;
    }
    return node;
  }

  private String sha256(String value) {
    try {
      return HexFormat.of().formatHex(
        MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))
      );
    } catch (java.security.NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 is unavailable", exception);
    }
  }

  private List<String> parseStringList(String value) {
    try {
      return objectMapper.readValue(value, STRING_LIST);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Invalid Reference Data string list", exception);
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
      throw new IllegalStateException("Unable to serialize Reference Data audit", exception);
    }
  }

  private record OfficialWorldManifest(
    String worldCode,
    String worldName,
    int revisionNo,
    String schemaVersion
  ) {
  }

  public record ActiveReferenceDataBundle(
    ActiveWorld world,
    ActiveModelProfile modelProfile,
    ActiveGenerationPolicy generationPolicy,
    ActiveQuotaPlan quotaPlan
  ) {
  }

  public record ActiveWorld(
    String code,
    String name,
    String revisionId,
    int revisionNo,
    String schemaVersion,
    String contentHash
  ) {
  }

  public record ActiveModelProfile(
    String code,
    String name,
    String revisionId,
    int revisionNo,
    String profileKind,
    String capabilityTier,
    String outputContract,
    List<String> providerRouteCodes,
    String contentHash
  ) {
  }

  public record ActiveGenerationPolicy(
    String code,
    String name,
    String releaseId,
    int releaseNo,
    String worldSchemaVersion,
    String outputContract,
    GenerationPolicyRules rules,
    String contentHash
  ) {
  }

  public record ActiveQuotaPlan(
    String code,
    String name,
    String revisionId,
    int revisionNo,
    int dailyTurnLimit,
    int dailyTokenLimit,
    int maxCharacterCount,
    int maxActiveAdventureCount,
    boolean canUploadCustomWorld,
    List<String> eligibleModelProfileCodes,
    String contentHash
  ) {
  }
}

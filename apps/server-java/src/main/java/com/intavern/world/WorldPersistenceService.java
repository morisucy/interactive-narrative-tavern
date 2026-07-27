package com.intavern.world;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.intavern.adventure.AdventureRules;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.reference.OfficialWorldManifestValidator;
import com.intavern.world.WorldObjectStorage.StoredWorldSource;
import com.intavern.world.WorldPayloads.CustomWorldUploadPayload;
import com.intavern.world.WorldPayloads.PrivateWorldRevisionPayload;
import com.intavern.world.persistence.CustomWorldUploadRecord;
import com.intavern.world.persistence.WorldMapper;
import com.intavern.world.persistence.WorldRecord;
import com.intavern.world.persistence.WorldRevisionRecord;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorldPersistenceService {

  private final WorldMapper mapper;
  private final ObjectMapper objectMapper;
  private final OfficialWorldManifestValidator validator;
  private final AdventureRules rules;
  private final WorldSafetyAssessor safetyAssessor;
  private final Clock clock;

  public WorldPersistenceService(
    WorldMapper mapper,
    ObjectMapper objectMapper,
    OfficialWorldManifestValidator validator,
    AdventureRules rules,
    WorldSafetyAssessor safetyAssessor,
    Clock clock
  ) {
    this.mapper = mapper;
    this.objectMapper = objectMapper;
    this.validator = validator;
    this.rules = rules;
    this.safetyAssessor = safetyAssessor;
    this.clock = clock;
  }

  @Transactional
  public String startUpload(String accountId, String commandId, String sourceText, StoredWorldSource source) {
    Instant now = clock.instant();
    if (source != null) {
      mapper.insertAsset(
        source.assetId(), accountId, source.bucket(), source.objectKey(), source.originalFileName(),
        source.mimeType(), source.sizeBytes(), source.checksum(), now
      );
    }
    String uploadId = UUID.randomUUID().toString();
    mapper.insertUpload(uploadId, accountId, commandId, source == null ? null : source.assetId(), sourceText, now);
    return uploadId;
  }

  public String startUpload(String accountId, String sourceText, StoredWorldSource source) {
    return startUpload(accountId, UUID.randomUUID().toString(), sourceText, source);
  }

  @Transactional
  public PrivateWorldRevisionPayload persistRevision(
    String accountId,
    String requestedWorldId,
    String uploadId,
    JsonNode candidate
  ) {
    Instant now = clock.instant();
    boolean creatingWorld = requestedWorldId == null || requestedWorldId.isBlank();
    String worldId = creatingWorld ? UUID.randomUUID().toString() : requestedWorldId;
    WorldRecord world = creatingWorld ? null : mapper.findOwnedWorldForUpdate(accountId, worldId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    String worldCode = world == null ? "CUSTOM_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase() : world.worldCode();
    int revisionNo = world == null ? 1 : mapper.nextRevisionNo(worldId);
    ObjectNode manifest = normalize(candidate, worldCode, revisionNo);
    if (world != null) {
      // World identity is stable; changing a revision must not rename existing Adventures.
      manifest.put("worldName", world.worldName());
    }
    validate(manifest);
    String contentHash = contentHash(manifest);

    if (world != null) {
      WorldRevisionRecord duplicate = mapper.findRevisionByHash(accountId, worldId, contentHash).orElse(null);
      if (duplicate != null) {
        if (!"ACTIVE".equals(duplicate.lifecycle())) {
          throw new BusinessException(ErrorCode.CONFLICT, Map.of(
            "reason", "An identical revision is retired and cannot be selected for a new Adventure"
          ));
        }
        mapper.completeUpload(uploadId, accountId, duplicate.manifestJson(), contentHash, worldId, duplicate.worldRevisionId(), now);
        return payload(duplicate);
      }
    }

    WorldSafetyAssessor.Assessment safety = safetyAssessor.assess(manifest);
    String lifecycle = "PASSED".equals(safety.status()) ? "ACTIVE" : "DRAFT";
    String worldName = manifest.path("worldName").asText();
    if (world == null) {
      mapper.insertWorld(worldId, worldCode, worldName, accountId, now);
    } else if ("ACTIVE".equals(lifecycle)) {
      // The database permits one active revision per World; old revisions remain pinned by Adventures.
      mapper.retireActiveRevisions(worldId, now);
    }
    String revisionId = UUID.randomUUID().toString();
    String manifestJson = json(manifest);
    mapper.insertRevision(revisionId, worldId, revisionNo, lifecycle, contentHash, manifestJson, now);
    mapper.insertSafetyAssessment(revisionId, safety.status(), json(safety.reasonCodes()), now);
    mapper.completeUpload(uploadId, accountId, manifestJson, contentHash, worldId, revisionId, now);
    return mapper.findOwnedRevision(accountId, revisionId).map(this::payload).orElseThrow();
  }

  @Transactional
  public void failUpload(String accountId, String uploadId, String code, List<String> errors) {
    mapper.failUpload(uploadId, accountId, json(Map.of("code", code, "errors", errors)), clock.instant());
  }

  @Transactional(readOnly = true)
  public List<PrivateWorldRevisionPayload> list(String accountId) {
    return mapper.listOwnedRevisions(accountId).stream().map(this::payload).toList();
  }

  @Transactional(readOnly = true)
  public CustomWorldUploadPayload upload(String accountId, String uploadId) {
    return mapper.findOwnedUpload(accountId, uploadId).map(this::uploadPayload)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
  }

  @Transactional(readOnly = true)
  public Optional<PrivateWorldRevisionPayload> replayCompleted(String accountId, String commandId) {
    CustomWorldUploadRecord upload = mapper.findOwnedUploadByCommand(accountId, commandId).orElse(null);
    if (upload == null) return Optional.empty();
    if (!"PARSED".equals(upload.status()) || upload.worldRevisionId() == null) {
      throw new BusinessException(ErrorCode.CONFLICT, Map.of(
        "uploadId", upload.uploadId(), "status", upload.status()
      ));
    }
    return Optional.of(mapper.findOwnedRevision(accountId, upload.worldRevisionId())
      .map(this::payload)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND)));
  }

  private ObjectNode normalize(JsonNode candidate, String worldCode, int revisionNo) {
    if (candidate == null || !candidate.isObject()) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED, Map.of("errors", List.of("Manifest must be a JSON object")));
    }
    ObjectNode manifest = ((ObjectNode) candidate).deepCopy();
    manifest.put("worldCode", worldCode);
    manifest.put("revisionNo", revisionNo);
    manifest.put("schemaVersion", "intavern.world.v1");
    return manifest;
  }

  private void validate(JsonNode manifest) {
    try {
      validator.validate(manifest);
      rules.parseConfig(json(manifest));
    } catch (RuntimeException exception) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED, Map.of(
        "errors", List.of(safeValidationMessage(exception.getMessage()))
      ));
    }
  }

  private String safeValidationMessage(String message) {
    if (message == null || message.isBlank()) return "World manifest validation failed";
    return message.substring(0, Math.min(message.length(), 1000));
  }

  private String contentHash(ObjectNode manifest) {
    ObjectNode content = manifest.deepCopy();
    content.remove("revisionNo");
    try {
      byte[] bytes = objectMapper.writeValueAsString(content).getBytes(StandardCharsets.UTF_8);
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (Exception exception) {
      throw new IllegalStateException("Unable to hash World manifest", exception);
    }
  }

  private PrivateWorldRevisionPayload payload(WorldRevisionRecord row) {
    try {
      return new PrivateWorldRevisionPayload(
        row.worldId(), row.worldRevisionId(), row.worldCode(), row.worldName(), row.revisionNo(),
        row.lifecycle(), row.safetyStatus(), objectMapper.readValue(
          row.safetyReasonCodesJson(), new TypeReference<List<String>>() {}
        ),
        objectMapper.readTree(row.manifestJson()),
        row.visibility(), row.reviewId(), row.reviewStatus(), row.reviewAttemptNo(), row.reviewVersion(),
        row.createdAt()
      );
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Persisted World Revision is invalid", exception);
    }
  }

  private CustomWorldUploadPayload uploadPayload(CustomWorldUploadRecord row) {
    String failureCode = null;
    List<String> errors = List.of();
    if (row.failureReason() != null && !row.failureReason().isBlank()) {
      try {
        JsonNode failure = objectMapper.readTree(row.failureReason());
        failureCode = failure.path("code").asText("PROCESSING_FAILED");
        errors = objectMapper.convertValue(failure.path("errors"), new TypeReference<List<String>>() {});
      } catch (JsonProcessingException ignored) {
        failureCode = "PROCESSING_FAILED";
        errors = List.of("World processing failed");
      }
    }
    return new CustomWorldUploadPayload(
      row.uploadId(), row.status(), failureCode, errors, row.worldId(), row.worldRevisionId(),
      row.createdAt(), row.updatedAt()
    );
  }

  private String json(Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Unable to serialize World data", exception);
    }
  }
}

package com.intavern.world;

import com.fasterxml.jackson.databind.JsonNode;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.security.AuthenticatedPrincipal;
import com.intavern.world.WorldObjectStorage.StoredWorldSource;
import com.intavern.world.WorldPayloads.CustomWorldUploadPayload;
import com.intavern.world.WorldPayloads.PrivateWorldRevisionPayload;
import com.intavern.world.dto.CreateCustomWorldRequest;
import com.intavern.world.dto.CreateStructuredWorldRequest;
import com.intavern.world.persistence.EligibleWorldModelRecord;
import com.intavern.world.persistence.WorldMapper;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class WorldService {

  private final WorldMapper mapper;
  private final WorldObjectStorage storage;
  private final WorldPersistenceService persistence;
  private final WorldGenerationAttemptService generationAttempts;
  private final Clock clock;

  public WorldService(
    WorldMapper mapper,
    WorldObjectStorage storage,
    WorldPersistenceService persistence,
    WorldGenerationAttemptService generationAttempts,
    Clock clock
  ) {
    this.mapper = mapper;
    this.storage = storage;
    this.persistence = persistence;
    this.generationAttempts = generationAttempts;
    this.clock = clock;
  }

  public PrivateWorldRevisionPayload createFromText(
    AuthenticatedPrincipal principal,
    CreateCustomWorldRequest request
  ) {
    assertCanManage(principal);
    PrivateWorldRevisionPayload replay = persistence.replayCompleted(
      principal.accountId(), request.commandId()
    ).orElse(null);
    if (replay != null) return replay;
    EligibleWorldModelRecord model = eligibleModel(principal, request.modelProfileCode());
    String uploadId = persistence.startUpload(principal.accountId(), request.commandId(), request.sourceText(), null);
    try {
      JsonNode manifest = generationAttempts.generate(principal.accountId(), model, request.sourceText(), uploadId);
      return persistence.persistRevision(principal.accountId(), request.worldId(), uploadId, manifest);
    } catch (RuntimeException exception) {
      persistence.failUpload(principal.accountId(), uploadId, "WORLD_PROCESSING_FAILED", List.of(safeMessage(exception)));
      throw exception;
    }
  }

  public PrivateWorldRevisionPayload createFromStructured(
    AuthenticatedPrincipal principal,
    CreateStructuredWorldRequest request
  ) {
    assertCanManage(principal);
    PrivateWorldRevisionPayload replay = persistence.replayCompleted(
      principal.accountId(), request.commandId()
    ).orElse(null);
    if (replay != null) return replay;
    int manifestBytes = request.manifest() == null
      ? 0 : request.manifest().toString().getBytes(StandardCharsets.UTF_8).length;
    if (manifestBytes == 0 || manifestBytes > WorldObjectStorage.MAX_UPLOAD_BYTES) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED, Map.of(
        "field", "manifest", "reason", "Manifest must be between 1 byte and 1 MiB"
      ));
    }
    String uploadId = persistence.startUpload(principal.accountId(), request.commandId(), null, null);
    try {
      return persistence.persistRevision(principal.accountId(), request.worldId(), uploadId, request.manifest());
    } catch (RuntimeException exception) {
      persistence.failUpload(principal.accountId(), uploadId, "WORLD_VALIDATION_FAILED", List.of(safeMessage(exception)));
      throw exception;
    }
  }

  public PrivateWorldRevisionPayload createFromFile(
    AuthenticatedPrincipal principal,
    String commandId,
    String modelProfileCode,
    String worldId,
    String originalName,
    String mimeType,
    byte[] content
  ) {
    assertCanManage(principal);
    PrivateWorldRevisionPayload replay = persistence.replayCompleted(principal.accountId(), commandId).orElse(null);
    if (replay != null) return replay;
    if (!isAllowedMime(mimeType)) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED, Map.of(
        "field", "file", "reason", "Only text/plain, text/markdown, and application/json are accepted"
      ));
    }
    String text = decodeUtf8(content);
    if (text.length() < 100 || text.length() > 100_000) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED, Map.of(
        "field", "file", "reason", "Text content must contain between 100 and 100000 characters"
      ));
    }
    EligibleWorldModelRecord model = eligibleModel(principal, modelProfileCode);
    if (mapper.countOwnedAssetByChecksum(principal.accountId(), storage.checksum(content)) > 0) {
      throw new BusinessException(ErrorCode.CONFLICT, Map.of("reason", "This source file was already uploaded"));
    }
    StoredWorldSource source = storage.store(principal.accountId(), originalName, mimeType, content);
    String uploadId = null;
    try {
      uploadId = persistence.startUpload(principal.accountId(), commandId, text, source);
      JsonNode manifest = generationAttempts.generate(principal.accountId(), model, text, uploadId);
      return persistence.persistRevision(principal.accountId(), worldId, uploadId, manifest);
    } catch (RuntimeException exception) {
      if (uploadId != null) {
        persistence.failUpload(principal.accountId(), uploadId, "WORLD_PROCESSING_FAILED", List.of(safeMessage(exception)));
      } else {
        storage.delete(source);
      }
      throw exception;
    }
  }

  public PrivateWorldRevisionPayload createFromFile(
    AuthenticatedPrincipal principal,
    String modelProfileCode,
    String worldId,
    String originalName,
    String mimeType,
    byte[] content
  ) {
    return createFromFile(
      principal, java.util.UUID.randomUUID().toString(), modelProfileCode,
      worldId, originalName, mimeType, content
    );
  }

  public List<PrivateWorldRevisionPayload> list(AuthenticatedPrincipal principal) {
    assertCanManage(principal);
    return persistence.list(principal.accountId());
  }

  public CustomWorldUploadPayload upload(AuthenticatedPrincipal principal, String uploadId) {
    assertCanManage(principal);
    return persistence.upload(principal.accountId(), uploadId);
  }

  private EligibleWorldModelRecord eligibleModel(AuthenticatedPrincipal principal, String code) {
    return mapper.findEligibleModel(principal.accountId(), code.trim(), clock.instant())
      .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED, Map.of(
        "field", "modelProfileCode", "reason", "Model Profile is not eligible for custom World generation"
      )));
  }

  private void assertCanManage(AuthenticatedPrincipal principal) {
    if (!"ACTIVE".equals(principal.account().status())
      || !Boolean.TRUE.equals(principal.capabilities().featureFlags().get("gameplay.custom-world"))
      || principal.capabilities().currentQuota() == null
      || !principal.capabilities().currentQuota().canUploadCustomWorld()) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
  }

  private boolean isAllowedMime(String mimeType) {
    return "text/plain".equalsIgnoreCase(mimeType)
      || "text/markdown".equalsIgnoreCase(mimeType)
      || "application/json".equalsIgnoreCase(mimeType);
  }

  private String decodeUtf8(byte[] content) {
    try {
      CharBuffer decoded = StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(content));
      return decoded.toString();
    } catch (CharacterCodingException exception) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED, Map.of(
        "field", "file", "reason", "File must be valid UTF-8 text"
      ));
    }
  }

  private String safeMessage(RuntimeException exception) {
    String message = exception.getMessage();
    return message == null || message.isBlank() ? "World processing failed" : message.substring(0, Math.min(message.length(), 1000));
  }
}

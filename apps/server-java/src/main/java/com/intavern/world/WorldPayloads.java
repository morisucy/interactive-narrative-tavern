package com.intavern.world;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.List;

public final class WorldPayloads {

  private WorldPayloads() {
  }

  public record PrivateWorldRevisionPayload(
    String worldId,
    String worldRevisionId,
    String worldCode,
    String worldName,
    int revisionNo,
    String lifecycle,
    String safetyStatus,
    List<String> safetyReasonCodes,
    JsonNode manifest,
    String visibility,
    String reviewId,
    String reviewStatus,
    Integer reviewAttemptNo,
    Integer reviewVersion,
    Instant createdAt
  ) {
  }

  public record CustomWorldUploadPayload(
    String uploadId,
    String status,
    String failureCode,
    List<String> validationErrors,
    String worldId,
    String worldRevisionId,
    Instant createdAt,
    Instant updatedAt
  ) {
  }
}

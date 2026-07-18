package com.intavern.world;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.List;

public final class WorldGovernancePayloads {

  private WorldGovernancePayloads() {
  }

  public record GovernanceRevisionPayload(
    String worldId,
    String worldRevisionId,
    String worldCode,
    String worldName,
    String ownerAccountId,
    String visibility,
    int revisionNo,
    String lifecycle,
    String safetyAssessmentStatus,
    String reviewId,
    Integer reviewAttemptNo,
    String reviewStatus,
    Integer reviewVersion,
    String decisionReason,
    List<String> reviewEvidence,
    String safetyAction,
    Integer safetyEventNo,
    String safetyReasonCode,
    String safetyReason,
    List<String> safetyEvidence,
    String previousRevisionId,
    JsonNode previousManifest,
    JsonNode manifest,
    Instant createdAt,
    Instant updatedAt
  ) {
    public boolean blocked() {
      return "BLOCK".equals(safetyAction);
    }
  }
}

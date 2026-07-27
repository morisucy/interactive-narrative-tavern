package com.intavern.adventure;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class AdventurePayloads {

  private AdventurePayloads() {
  }

  public record ChoicePayload(String choiceId, String text) {
  }

  public record AdventureSnapshotPayload(
    String narrative,
    List<ChoicePayload> choices,
    Map<String, Integer> attributes
  ) {
  }

  public record ModelProfileOptionPayload(
    String code,
    String name,
    String capabilityTier
  ) {
  }

  public record AdventureAttributeOptionPayload(
    String id,
    int initialValue,
    int minimum,
    int maximum
  ) {
  }

  public record AdventureTalentOptionPayload(
    String id,
    String name,
    String description
  ) {
  }

  public record AdventureOptionPayload(
    String worldRevisionId,
    String worldCode,
    String worldName,
    boolean official,
    boolean owned,
    List<ModelProfileOptionPayload> modelProfiles,
    List<AdventureAttributeOptionPayload> attributes,
    List<AdventureTalentOptionPayload> talents
  ) {
  }

  public record CharacterPayload(
    String characterId,
    String name,
    String className,
    String bio,
    String age,
    String gender,
    String personality,
    String origin,
    Map<String, Integer> attributes,
    List<String> talentIds
  ) {
  }

  public record TurnPayload(
    String turnId,
    int turnNo,
    String actionType,
    String storyText,
    List<ChoicePayload> choices,
    String eventCode,
    String eventDescription,
    Map<String, Integer> attributeChanges,
    String generationPolicyReleaseId,
    String ruleVersion,
    String endingType,
    Instant createdAt
  ) {
  }

  public record AdventureLegacyPayload(
    int cycleNo,
    boolean newGamePlusAvailable,
    String predecessorAdventureId,
    String predecessorWorldName,
    String successorAdventureId,
    String successorWorldName,
    Map<String, Integer> inheritedAttributeBonuses,
    List<String> inheritedTalentUnlocks
  ) {
  }

  public record AdventurePayload(
    String adventureId,
    String status,
    int version,
    String worldRevisionId,
    String worldCode,
    String worldName,
    String preferredModelProfileCode,
    CharacterPayload character,
    AdventureSnapshotPayload snapshot,
    List<TurnPayload> turns,
    AdventureLegacyPayload legacy,
    Instant createdAt,
    Instant updatedAt
  ) {
  }

  public record GenerationAttemptPayload(
    String attemptId,
    String commandId,
    String kind,
    int expectedVersion,
    String status,
    String failureCode,
    String failureMessage,
    Instant cancellationRequestedAt,
    Instant createdAt,
    Instant completedAt,
    AdventurePayload adventure
  ) {
  }
}

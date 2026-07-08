package com.intavern.user.persistence;

import java.time.Instant;

public record SaveSummaryRecord(
  String sessionId,
  String characterId,
  String characterName,
  String playerClass,
  String playerBio,
  String age,
  String gender,
  String personality,
  String origin,
  String worldName,
  String worldType,
  Instant updatedAt,
  int roundCount,
  boolean isFinished,
  String finalTitle,
  String finalComment,
  String pendingEvent,
  String pendingOptionsJson,
  String currentAttributesJson,
  String talentsJson,
  String customWorldConfigJson
) {
}

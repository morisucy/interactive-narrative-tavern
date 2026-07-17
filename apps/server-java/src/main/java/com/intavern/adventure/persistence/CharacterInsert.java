package com.intavern.adventure.persistence;

import java.time.Instant;

public record CharacterInsert(
  String id,
  String accountId,
  String worldRevisionId,
  String name,
  String className,
  String bio,
  String age,
  String gender,
  String personality,
  String origin,
  String attributesJson,
  String talentsJson,
  Instant now
) {
}

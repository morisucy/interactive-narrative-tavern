package com.intavern.auth.persistence;

import java.time.Instant;

public record AuthRegistrationInsert(
  String id,
  String email,
  String nickname,
  String passwordHash,
  String status,
  String registerSource,
  Instant emailVerifiedAt,
  Instant registeredAt
) {
  public AuthRegistrationInsert(
    String id,
    String email,
    String nickname,
    String passwordHash,
    Instant registeredAt
  ) {
    this(id, email, nickname, passwordHash, "ACTIVE", "LOCAL", registeredAt, registeredAt);
  }
}

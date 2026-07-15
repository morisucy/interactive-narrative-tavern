package com.intavern.auth.persistence;

import java.time.Instant;

public record AuthRegistrationInsert(
  String id,
  String email,
  String nickname,
  String passwordHash,
  Instant registeredAt
) {
}

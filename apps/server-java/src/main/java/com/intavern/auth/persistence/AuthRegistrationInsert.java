package com.intavern.auth.persistence;

public record AuthRegistrationInsert(
  String id,
  String email,
  String nickname,
  String passwordHash
) {
}

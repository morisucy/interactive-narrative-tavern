package com.intavern.auth.persistence;

public record AuthUserRecord(
  String id,
  String email,
  String nickname,
  String passwordHash,
  String role,
  String status,
  String profileDisplayName,
  String profileLocale,
  String profileTimezone
) {
}

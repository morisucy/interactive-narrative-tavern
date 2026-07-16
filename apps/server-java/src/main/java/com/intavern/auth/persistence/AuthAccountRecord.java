package com.intavern.auth.persistence;

public record AuthAccountRecord(
  String id,
  String email,
  String nickname,
  String passwordHash,
  String legacyRole,
  String status,
  String profileDisplayName,
  String profileLocale,
  String profileTimezone
) {
}

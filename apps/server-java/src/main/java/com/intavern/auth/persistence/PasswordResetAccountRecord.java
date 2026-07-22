package com.intavern.auth.persistence;

public record PasswordResetAccountRecord(
  String id,
  String email,
  String passwordHash,
  String status
) {
}

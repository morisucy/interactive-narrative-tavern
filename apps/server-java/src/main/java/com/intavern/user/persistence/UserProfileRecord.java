package com.intavern.user.persistence;

public record UserProfileRecord(
  String userId,
  String email,
  String nickname,
  String role,
  String status,
  String displayName,
  String locale,
  String timezone
) {
}

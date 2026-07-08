package com.intavern.user.dto;

public record UpdateProfileRequest(
  String nickname,
  String displayName,
  String locale,
  String timezone
) {
}

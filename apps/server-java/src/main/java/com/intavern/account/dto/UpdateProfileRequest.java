package com.intavern.account.dto;

public record UpdateProfileRequest(
  String nickname,
  String displayName,
  String locale,
  String timezone
) {
}

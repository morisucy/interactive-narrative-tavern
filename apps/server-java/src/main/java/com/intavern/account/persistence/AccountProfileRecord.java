package com.intavern.account.persistence;

public record AccountProfileRecord(
  String accountId,
  String email,
  String nickname,
  String status,
  String displayName,
  String locale,
  String timezone
) {
}

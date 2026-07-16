package com.intavern.reference.persistence;

public record ActiveQuotaPlanRevisionRecord(
  String quotaPlanId,
  String quotaPlanCode,
  String quotaPlanName,
  String revisionId,
  int revisionNo,
  int dailyTurnLimit,
  int dailyTokenLimit,
  int maxCharacterCount,
  int maxActiveAdventureCount,
  boolean canUploadCustomWorld,
  String eligibleModelProfileCodesJson,
  String contentHash
) {
}

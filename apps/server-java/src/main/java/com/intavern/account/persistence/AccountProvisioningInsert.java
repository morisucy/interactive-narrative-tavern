package com.intavern.account.persistence;

import java.time.Instant;

public record AccountProvisioningInsert(
  String id,
  String email,
  String nickname,
  String passwordHash,
  String status,
  String registerSource,
  Instant emailVerifiedAt,
  Instant createdAt
) {
}

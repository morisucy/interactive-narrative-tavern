package com.intavern.world.persistence;

import java.time.Instant;

public record CustomWorldUploadRecord(
  String uploadId,
  String accountId,
  String status,
  String failureReason,
  String worldId,
  String worldRevisionId,
  Instant createdAt,
  Instant updatedAt
) {
}

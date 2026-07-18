package com.intavern.world.persistence;

public record WorldReviewRecord(
  String reviewId,
  String worldRevisionId,
  String status,
  int version,
  String submittedByAccountId
) {
}

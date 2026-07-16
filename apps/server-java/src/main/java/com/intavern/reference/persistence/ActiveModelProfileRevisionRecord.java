package com.intavern.reference.persistence;

public record ActiveModelProfileRevisionRecord(
  String modelProfileId,
  String modelProfileCode,
  String modelProfileName,
  String revisionId,
  int revisionNo,
  String profileKind,
  String capabilityTier,
  String outputContract,
  String providerRouteCodesJson,
  String contentHash
) {
}

package com.intavern.adventure.persistence;

public record ProviderRequestRow(
  String attemptId,
  int requestNo,
  String modelProfileRevisionId,
  String ephemeralModelProfileRevisionId,
  String providerRouteCode,
  String status,
  String rawResponseText,
  String providerModel,
  Integer promptTokens,
  Integer completionTokens,
  String failureCode
) {
}

package com.intavern.adventure.persistence;

public record ProviderRequestContext(
  int requestNo,
  String modelProfileRevisionId,
  String ephemeralModelProfileRevisionId,
  String providerRouteCodesJson
) {
}

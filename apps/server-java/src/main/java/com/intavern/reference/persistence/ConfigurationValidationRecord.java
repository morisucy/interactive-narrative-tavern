package com.intavern.reference.persistence;

public record ConfigurationValidationRecord(
  String kind,
  String id,
  String rootCode,
  String detailsJson
) {
}

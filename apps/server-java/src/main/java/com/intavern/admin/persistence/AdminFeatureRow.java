package com.intavern.admin.persistence;

/** Feature policy projection for one Account, independent of Permission and Quota. */
public record AdminFeatureRow(
  String code,
  String name,
  String description,
  String category,
  boolean defaultEnabled,
  Boolean assignedEnabled,
  boolean enabled
) {
}

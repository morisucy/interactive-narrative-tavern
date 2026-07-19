package com.intavern.admin.persistence;

/**
 * Read projection of one Permission from the catalog for the read-only Access
 * view (code, human name, and module grouping).
 */
public record AdminPermissionRow(
  String code,
  String name,
  String module
) {
}

package com.intavern.admin.persistence;

/**
 * Read projection of one role with its granted permission codes for the
 * read-only Access catalog. permissionCodes is a comma-joined, sorted list.
 */
public record AdminRoleRow(
  String code,
  String name,
  String description,
  boolean isSystem,
  long assignmentCount,
  String permissionCodes,
  String menuIds
) {
}

package com.intavern.admin.persistence;

/** Navigation catalog entry. A Menu Grant controls visibility, never API authorization. */
public record AdminMenuRow(
  String id,
  String clientApplicationCode,
  String clientApplicationName,
  String code,
  String name,
  String path,
  String requiredPermissionCode
) {
}

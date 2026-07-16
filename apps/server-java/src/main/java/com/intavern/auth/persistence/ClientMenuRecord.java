package com.intavern.auth.persistence;

public record ClientMenuRecord(
  String clientApplicationCode,
  String code,
  String name,
  String path,
  String icon,
  String parentId,
  String menuType,
  int sortNo,
  String requiredPermissionCode
) {
}

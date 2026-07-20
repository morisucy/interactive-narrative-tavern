package com.intavern.admin.persistence;

/** Read projection of one built-in Role Template and its immutable starting grants. */
public record AdminRoleTemplateRow(
  String code,
  String name,
  String description,
  String permissionCodes,
  String menuIds
) {
}

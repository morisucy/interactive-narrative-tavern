package com.intavern.admin.persistence;

import java.time.Instant;

/**
 * Read projection of one AuditLog entry for the governance/support audit query.
 * The detail is the stored action metadata (e.g. reason, outcome, roleCode);
 * it never contains LLM raw content, which is kept out of AuditLog by design.
 */
public record AdminAuditLogRow(
  String id,
  String actorAccountId,
  String action,
  String targetType,
  String targetId,
  String traceId,
  String detail,
  Instant createdAt
) {
}

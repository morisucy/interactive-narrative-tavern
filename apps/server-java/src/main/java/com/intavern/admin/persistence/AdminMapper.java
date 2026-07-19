package com.intavern.admin.persistence;

import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AdminMapper {

  long countAccounts();

  List<AdminAccountRow> listAccounts(@Param("limit") int limit, @Param("offset") int offset);

  AdminAccountRow findAccountById(@Param("accountId") String accountId);

  long countRoleAssignments(@Param("roleCode") String roleCode);

  boolean roleExists(@Param("roleCode") String roleCode);

  List<AdminRoleRow> listRoleAccess();

  List<AdminPermissionRow> listPermissionCatalog();

  int assignRole(
    @Param("accountId") String accountId,
    @Param("roleCode") String roleCode,
    @Param("actorAccountId") String actorAccountId,
    @Param("assignedAt") Instant assignedAt
  );

  int revokeRole(@Param("accountId") String accountId, @Param("roleCode") String roleCode);

  int updateAccountStatus(
    @Param("accountId") String accountId,
    @Param("status") String status,
    @Param("updatedAt") Instant updatedAt
  );

  int revokeActiveSessionsForAccount(
    @Param("accountId") String accountId,
    @Param("revokedAt") Instant revokedAt
  );

  java.util.List<AdminSessionRow> listAccountSessions(@Param("accountId") String accountId);

  String findSessionOwner(@Param("sessionId") String sessionId);

  int revokeSession(
    @Param("accountId") String accountId,
    @Param("sessionId") String sessionId,
    @Param("revokedAt") Instant revokedAt
  );

  void insertAccountSupportAudit(
    @Param("id") String id,
    @Param("actorAccountId") String actorAccountId,
    @Param("action") String action,
    @Param("targetAccountId") String targetAccountId,
    @Param("requestId") String requestId,
    @Param("reason") String reason,
    @Param("outcome") String outcome,
    @Param("createdAt") Instant createdAt
  );

  void insertRoleAssignmentAudit(
    @Param("id") String id,
    @Param("actorAccountId") String actorAccountId,
    @Param("action") String action,
    @Param("targetAccountId") String targetAccountId,
    @Param("requestId") String requestId,
    @Param("roleCode") String roleCode,
    @Param("outcome") String outcome,
    @Param("createdAt") Instant createdAt
  );

  long countAdventures();

  boolean adventureExists(@Param("adventureId") String adventureId);

  List<AdminAttemptDiagnosticsRow> listAttemptDiagnostics(@Param("adventureId") String adventureId);

  List<AdminAdventureRecord> listAdventures(@Param("limit") int limit, @Param("offset") int offset);

  long countAuditLogs(
    @Param("actorAccountId") String actorAccountId,
    @Param("action") String action,
    @Param("targetId") String targetId,
    @Param("from") Instant from,
    @Param("to") Instant to
  );

  List<AdminAuditLogRow> listAuditLogs(
    @Param("actorAccountId") String actorAccountId,
    @Param("action") String action,
    @Param("targetId") String targetId,
    @Param("from") Instant from,
    @Param("to") Instant to,
    @Param("limit") int limit,
    @Param("offset") int offset
  );
}

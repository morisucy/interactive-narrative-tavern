package com.intavern.admin;

import com.intavern.admin.persistence.AdminMapper;
import com.intavern.admin.persistence.AdminAccountRow;
import com.intavern.admin.persistence.AdminAdventureRecord;
import com.intavern.admin.persistence.AdminAttemptDiagnosticsRow;
import com.intavern.admin.persistence.AdminAuditLogRow;
import com.intavern.admin.persistence.AdminRoleRow;
import com.intavern.admin.persistence.AdminPermissionRow;
import com.intavern.admin.persistence.AdminSessionRow;
import com.intavern.common.api.PageResponse;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.security.AuthenticatedPrincipal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminService {

  private final AdminMapper adminMapper;
  private final Clock clock;

  public AdminService(AdminMapper adminMapper, Clock clock) {
    this.adminMapper = adminMapper;
    this.clock = clock;
  }

  public PageResponse<AdminAccountPayload> listAccounts(AuthenticatedPrincipal principal, int page, int limit) {
    Pagination pagination = normalize(page, limit);
    return new PageResponse<>(
      adminMapper.listAccounts(pagination.limit(), pagination.offset()).stream().map(this::toPayload).toList(),
      adminMapper.countAccounts(),
      pagination.page(),
      pagination.limit()
    );
  }

  public PageResponse<AdminAdventureRecord> listAdventures(AuthenticatedPrincipal principal, int page, int limit) {
    Pagination pagination = normalize(page, limit);
    return new PageResponse<>(
      adminMapper.listAdventures(pagination.limit(), pagination.offset()),
      adminMapper.countAdventures(),
      pagination.page(),
      pagination.limit()
    );
  }

  @Transactional
  public AdminAccountPayload assignRole(
    AuthenticatedPrincipal principal,
    String accountId,
    String roleCode,
    String requestId
  ) {
    AdminAccountRow existing = adminMapper.findAccountById(accountId);
    if (existing == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    if (!adminMapper.roleExists(roleCode)) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    Instant changedAt = clock.instant();
    int changed = adminMapper.assignRole(accountId, roleCode, principal.accountId(), changedAt);
    auditRoleChange(
      principal.accountId(),
      accountId,
      roleCode,
      "ACCOUNT_ROLE_ASSIGNED",
      changed == 0 ? "UNCHANGED" : "ASSIGNED",
      requestId,
      changedAt
    );
    return toPayload(adminMapper.findAccountById(accountId));
  }

  @Transactional
  public AdminAccountPayload revokeRole(
    AuthenticatedPrincipal principal,
    String accountId,
    String roleCode,
    String requestId
  ) {
    AdminAccountRow existing = adminMapper.findAccountById(accountId);
    if (existing == null || !adminMapper.roleExists(roleCode)) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    if ("ADMIN".equals(roleCode) && existing.roleCodes().contains("ADMIN") && adminMapper.countRoleAssignments("ADMIN") <= 1) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
    if (adminMapper.revokeRole(accountId, roleCode) == 0) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    Instant changedAt = clock.instant();
    auditRoleChange(
      principal.accountId(),
      accountId,
      roleCode,
      "ACCOUNT_ROLE_REVOKED",
      "REVOKED",
      requestId,
      changedAt
    );
    return toPayload(adminMapper.findAccountById(accountId));
  }

  private void auditRoleChange(
    String actorAccountId,
    String targetAccountId,
    String roleCode,
    String action,
    String outcome,
    String requestId,
    Instant createdAt
  ) {
    adminMapper.insertRoleAssignmentAudit(
      UUID.randomUUID().toString(),
      actorAccountId,
      action,
      targetAccountId,
      requestId,
      roleCode,
      outcome,
      createdAt
    );
  }

  @Transactional
  public AdminAccountPayload disableAccount(
    AuthenticatedPrincipal principal,
    String accountId,
    String reason,
    String requestId
  ) {
    AdminAccountRow existing = adminMapper.findAccountById(accountId);
    if (existing == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    if (accountId.equals(principal.accountId())) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
    if (existing.roleCodes().contains("ADMIN") && adminMapper.countRoleAssignments("ADMIN") <= 1) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
    Instant changedAt = clock.instant();
    int revokedSessions = adminMapper.revokeActiveSessionsForAccount(accountId, changedAt);
    adminMapper.updateAccountStatus(accountId, "DISABLED", changedAt);
    auditSupport(
      principal.accountId(), accountId, "ACCOUNT_DISABLED", reason,
      "DISABLED;revokedSessions=" + revokedSessions, requestId, changedAt
    );
    return toPayload(adminMapper.findAccountById(accountId));
  }

  @Transactional
  public AdminAccountPayload restoreAccount(
    AuthenticatedPrincipal principal,
    String accountId,
    String reason,
    String requestId
  ) {
    AdminAccountRow existing = adminMapper.findAccountById(accountId);
    if (existing == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    Instant changedAt = clock.instant();
    adminMapper.updateAccountStatus(accountId, "ACTIVE", changedAt);
    auditSupport(
      principal.accountId(), accountId, "ACCOUNT_RESTORED", reason, "ACTIVE", requestId, changedAt
    );
    return toPayload(adminMapper.findAccountById(accountId));
  }

  private void auditSupport(
    String actorAccountId,
    String targetAccountId,
    String action,
    String reason,
    String outcome,
    String requestId,
    Instant createdAt
  ) {
    adminMapper.insertAccountSupportAudit(
      UUID.randomUUID().toString(), actorAccountId, action, targetAccountId, requestId, reason, outcome, createdAt
    );
  }

  public List<AdminAttemptDiagnosticsPayload> listAdventureAttempts(
    AuthenticatedPrincipal principal,
    String adventureId
  ) {
    if (!adminMapper.adventureExists(adventureId)) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    return adminMapper.listAttemptDiagnostics(adventureId).stream().map(this::toDiagnostics).toList();
  }

  public PageResponse<AdminAuditLogPayload> listAuditLogs(
    AuthenticatedPrincipal principal,
    String actorAccountId,
    String action,
    String targetId,
    Instant from,
    Instant to,
    int page,
    int limit
  ) {
    if (from != null && to != null && !from.isBefore(to)) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    Pagination pagination = normalize(page, limit);
    List<AdminAuditLogPayload> rows = adminMapper
      .listAuditLogs(actorAccountId, action, targetId, from, to, pagination.limit(), pagination.offset())
      .stream()
      .map(this::toAuditLog)
      .toList();
    return new PageResponse<>(
      rows,
      adminMapper.countAuditLogs(actorAccountId, action, targetId, from, to),
      pagination.page(),
      pagination.limit()
    );
  }

  private AdminAuditLogPayload toAuditLog(AdminAuditLogRow row) {
    return new AdminAuditLogPayload(
      row.id(), row.actorAccountId(), row.action(), row.targetType(),
      row.targetId(), row.traceId(), row.detail(), row.createdAt()
    );
  }

  private AdminAttemptDiagnosticsPayload toDiagnostics(AdminAttemptDiagnosticsRow row) {
    Long durationMs = row.completedAt() == null
      ? null
      : Math.max(0L, Duration.between(row.createdAt(), row.completedAt()).toMillis());
    return new AdminAttemptDiagnosticsPayload(
      row.attemptId(), row.kind(), row.status(), row.commandId(), row.expectedVersion(),
      row.modelProfileRevisionId(), row.generationPolicyReleaseId(), row.providerModel(),
      row.promptTokens(), row.completionTokens(), row.failureCode(), row.providerRequestCount(),
      row.reservationStatus(), row.reservedTokens(), row.cancellationRequestedAt(), row.cancelledAt(),
      row.requestTraceId(), row.createdAt(), row.completedAt(), durationMs
    );
  }

  public List<AdminSessionPayload> listAccountSessions(AuthenticatedPrincipal principal, String accountId) {
    if (adminMapper.findAccountById(accountId) == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    return adminMapper.listAccountSessions(accountId).stream().map(this::toSession).toList();
  }

  @Transactional
  public AdminSessionPayload revokeSession(
    AuthenticatedPrincipal principal,
    String accountId,
    String sessionId,
    String reason,
    String requestId
  ) {
    if (adminMapper.findAccountById(accountId) == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    String owner = adminMapper.findSessionOwner(sessionId);
    if (owner == null || !owner.equals(accountId)) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    Instant revokedAt = clock.instant();
    int revoked = adminMapper.revokeSession(accountId, sessionId, revokedAt);
    auditSupport(
      principal.accountId(), accountId, "ACCOUNT_SESSION_REVOKED", reason,
      (revoked == 0 ? "ALREADY_INACTIVE" : "REVOKED") + ";sessionId=" + sessionId, requestId, revokedAt
    );
    return adminMapper.listAccountSessions(accountId).stream()
      .filter(session -> session.id().equals(sessionId))
      .findFirst()
      .map(this::toSession)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
  }

  private AdminSessionPayload toSession(AdminSessionRow row) {
    return new AdminSessionPayload(
      row.id(), row.status(), row.ipAddress(), row.userAgent(),
      row.deviceInfo(), row.createdAt(), row.lastActiveAt(), row.expiresAt()
    );
  }

  public AccessCatalogPayload accessCatalog(AuthenticatedPrincipal principal) {
    List<AdminRolePayload> roles = adminMapper.listRoleAccess().stream()
      .map(row -> new AdminRolePayload(
        row.code(), row.name(), row.description(), row.isSystem(), row.assignmentCount(),
        row.permissionCodes().isBlank() ? List.of() : Arrays.stream(row.permissionCodes().split(",")).toList()
      ))
      .toList();
    List<AdminPermissionPayload> permissions = adminMapper.listPermissionCatalog().stream()
      .map(row -> new AdminPermissionPayload(row.code(), row.name(), row.module()))
      .toList();
    return new AccessCatalogPayload(roles, permissions);
  }

  private Pagination normalize(int page, int limit) {
    int normalizedPage = Math.max(1, page);
    int normalizedLimit = Math.max(1, Math.min(limit, 100));
    return new Pagination(normalizedPage, normalizedLimit, (normalizedPage - 1) * normalizedLimit);
  }

  private AdminAccountPayload toPayload(AdminAccountRow row) {
    List<String> roles = row.roleCodes().isBlank()
      ? List.of()
      : Arrays.stream(row.roleCodes().split(",")).toList();
    return new AdminAccountPayload(
      row.accountId(),
      row.email(),
      row.nickname(),
      row.status(),
      roles,
      row.createdAt(),
      row.lastLoginAt()
    );
  }

  private record Pagination(int page, int limit, int offset) {
  }

  public record AdminAccountPayload(
    String accountId,
    String email,
    String nickname,
    String status,
    List<String> roles,
    Instant createdAt,
    Instant lastLoginAt
  ) {
  }

  public record AdminAttemptDiagnosticsPayload(
    String attemptId,
    String kind,
    String status,
    String commandId,
    int expectedVersion,
    String modelProfileRevisionId,
    String generationPolicyReleaseId,
    String providerModel,
    Integer promptTokens,
    Integer completionTokens,
    String failureCode,
    int providerRequestCount,
    String reservationStatus,
    int reservedTokens,
    Instant cancellationRequestedAt,
    Instant cancelledAt,
    String requestTraceId,
    Instant createdAt,
    Instant completedAt,
    Long durationMs
  ) {
  }

  public record AdminAuditLogPayload(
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

  public record AdminSessionPayload(
    String sessionId,
    String status,
    String ipAddress,
    String userAgent,
    String deviceInfo,
    Instant createdAt,
    Instant lastActiveAt,
    Instant expiresAt
  ) {
  }

  public record AdminRolePayload(
    String code,
    String name,
    String description,
    boolean isSystem,
    long assignmentCount,
    List<String> permissionCodes
  ) {
  }

  public record AdminPermissionPayload(
    String code,
    String name,
    String module
  ) {
  }

  public record AccessCatalogPayload(
    List<AdminRolePayload> roles,
    List<AdminPermissionPayload> permissions
  ) {
  }
}

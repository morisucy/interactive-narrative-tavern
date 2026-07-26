package com.intavern.admin;

import com.intavern.admin.persistence.AdminMapper;
import com.intavern.admin.persistence.AdminAccountRow;
import com.intavern.admin.persistence.AdminAdventureRecord;
import com.intavern.admin.persistence.AdminAttemptDiagnosticsRow;
import com.intavern.admin.persistence.AdminAuditLogRow;
import com.intavern.admin.persistence.AdminRoleRow;
import com.intavern.admin.persistence.AdminPermissionRow;
import com.intavern.admin.persistence.AdminRoleTemplateRow;
import com.intavern.admin.persistence.AdminMenuRow;
import com.intavern.admin.persistence.AdminFeatureRow;
import com.intavern.admin.persistence.AdminSessionRow;
import com.intavern.admin.persistence.AdminTurnDiagnosticsRow;
import com.intavern.auth.AccountVerificationMailService;
import com.intavern.auth.AccountMailDeliveryReconciliationService;
import com.intavern.auth.AccountMailDeliveryReconciliationService.Command;
import com.intavern.auth.AccountMailDeliveryReconciliationService.Decision;
import com.intavern.auth.AccountMailDeliveryReconciliationService.EvidenceSource;
import com.intavern.auth.AccountMailDeliveryReconciliationService.MailDeliveryReconciliationResult;
import com.intavern.auth.MailDeliveryFailureClass;
import com.intavern.auth.persistence.AccountMailDeliveryAdminRecord;
import com.intavern.auth.persistence.VerificationMailDeliveryRecord;
import com.intavern.common.api.PageResponse;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.security.AuthenticatedPrincipal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminService {

  private final AdminMapper adminMapper;
  private final Clock clock;
  private final AccountVerificationMailService verificationMailService;
  private final AccountMailDeliveryReconciliationService mailDeliveryReconciliation;

  @Autowired
  public AdminService(
    AdminMapper adminMapper,
    Clock clock,
    AccountVerificationMailService verificationMailService,
    AccountMailDeliveryReconciliationService mailDeliveryReconciliation
  ) {
    this.adminMapper = adminMapper;
    this.clock = clock;
    this.verificationMailService = verificationMailService;
    this.mailDeliveryReconciliation = mailDeliveryReconciliation;
  }

  AdminService(AdminMapper adminMapper, Clock clock) {
    this(adminMapper, clock, null, null);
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

  public AdminAdventureRecord getAdventure(AuthenticatedPrincipal principal, String adventureId) {
    AdminAdventureRecord adventure = adminMapper.findAdventureById(adventureId);
    if (adventure == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    return adventure;
  }

  @Transactional
  public AdminAccountPayload assignRole(
    AuthenticatedPrincipal principal,
    String accountId,
    String roleCode,
    String reason,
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
      reason,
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
    String reason,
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
      reason,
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
    String reason,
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
      reason,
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
    if (!"ACTIVE".equals(existing.status())) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    Instant changedAt = clock.instant();
    int revokedSessions = adminMapper.revokeActiveSessionsForAccount(accountId, changedAt);
    if (adminMapper.transitionAccountStatus(accountId, "ACTIVE", "DISABLED", changedAt) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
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
    if (!"DISABLED".equals(existing.status())) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    Instant changedAt = clock.instant();
    if (adminMapper.transitionAccountStatus(accountId, "DISABLED", "ACTIVE", changedAt) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    auditSupport(
      principal.accountId(), accountId, "ACCOUNT_RESTORED", reason, "ACTIVE", requestId, changedAt
    );
    return toPayload(adminMapper.findAccountById(accountId));
  }

  @Transactional
  public VerificationDeliveryCommandPayload resendVerification(
    AuthenticatedPrincipal principal,
    String accountId,
    String reason,
    String requestId
  ) {
    VerificationMailDeliveryRecord delivery = verificationMailService.resend(accountId);
    auditSupport(
      principal.accountId(), accountId, "ACCOUNT_VERIFICATION_DELIVERY_RESENT", reason,
      "QUEUED;deliveryId=" + delivery.deliveryId(), requestId, clock.instant()
    );
    return new VerificationDeliveryCommandPayload(delivery.deliveryId(), "QUEUED");
  }

  public List<VerificationDeliveryPayload> listVerificationDeliveries(
    AuthenticatedPrincipal principal,
    String accountId
  ) {
    return verificationMailService.list(accountId).stream().map(this::toPayload).toList();
  }

  public List<AccountMailDeliveryAdminRecord> listMailDeliveries(
    AuthenticatedPrincipal principal,
    String accountId
  ) {
    if (adminMapper.findAccountById(accountId) == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    return mailDeliveryReconciliation.list(accountId);
  }

  @Transactional
  public MailDeliveryReconciliationResult reconcileMailDelivery(
    AuthenticatedPrincipal principal,
    String accountId,
    String deliveryId,
    Decision decision,
    EvidenceSource evidenceSource,
    String evidenceReference,
    String reason,
    String requestId
  ) {
    return mailDeliveryReconciliation.reconcile(new Command(
      accountId,
      deliveryId,
      decision,
      evidenceSource,
      evidenceReference.trim(),
      reason.trim(),
      principal.accountId(),
      requestId
    ));
  }

  private VerificationDeliveryPayload toPayload(VerificationMailDeliveryRecord delivery) {
    return new VerificationDeliveryPayload(
      delivery.deliveryId(), delivery.status(), delivery.failureClass(), delivery.attemptCount(), delivery.lastAttemptAt(),
      delivery.lastErrorCode(), delivery.expiresAt(), delivery.createdAt(), delivery.updatedAt()
    );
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

  public List<AdminTurnDiagnosticsPayload> listAdventureTurns(
    AuthenticatedPrincipal principal,
    String adventureId
  ) {
    if (!adminMapper.adventureExists(adventureId)) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    return adminMapper.listTurnDiagnostics(adventureId).stream().map(this::toTurnDiagnostics).toList();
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

  private AdminTurnDiagnosticsPayload toTurnDiagnostics(AdminTurnDiagnosticsRow row) {
    return new AdminTurnDiagnosticsPayload(
      row.turnId(), row.generationAttemptId(), row.turnNo(), row.actionType(), row.promptVersion(),
      row.ruleVersion(), row.eventOccurred(), row.createdAt()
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
      .map(this::toRole)
      .toList();
    List<AdminPermissionPayload> permissions = adminMapper.listPermissionCatalog().stream()
      .map(row -> new AdminPermissionPayload(row.code(), row.name(), row.module()))
      .toList();
    List<AdminRoleTemplatePayload> templates = adminMapper.listRoleTemplates().stream()
      .map(this::toRoleTemplate)
      .toList();
    List<AdminMenuPayload> menus = adminMapper.listMenus().stream().map(this::toMenu).toList();
    return new AccessCatalogPayload(roles, permissions, templates, menus);
  }

  @Transactional
  public AdminRolePayload createCustomRole(
    AuthenticatedPrincipal principal,
    String code,
    String name,
    String description,
    String templateCode,
    String reason,
    String requestId
  ) {
    String normalizedCode = code.trim().toUpperCase(java.util.Locale.ROOT);
    String normalizedTemplate = blankToNull(templateCode);
    if (adminMapper.roleExists(normalizedCode)) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    if (normalizedTemplate != null && !adminMapper.roleTemplateExists(normalizedTemplate)) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    Instant now = clock.instant();
    String roleId = "role-custom-" + UUID.randomUUID();
    if (adminMapper.insertCustomRole(roleId, normalizedCode, name.trim(), blankToNull(description), now) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    if (normalizedTemplate != null) {
      adminMapper.copyTemplatePermissions(roleId, normalizedTemplate, now);
      adminMapper.copyTemplateMenus(roleId, normalizedTemplate, now);
    }
    auditAdminCommand(
      principal.accountId(), "ACCESS_ROLE_CREATED", "ROLE", normalizedCode, requestId, reason,
      "CREATED;template=" + (normalizedTemplate == null ? "NONE" : normalizedTemplate), now
    );
    return toRole(adminMapper.findRoleAccess(normalizedCode));
  }

  @Transactional
  public AdminRolePayload updateCustomRole(
    AuthenticatedPrincipal principal,
    String roleCode,
    String name,
    String description,
    List<String> permissionCodes,
    List<String> menuIds,
    String reason,
    String requestId
  ) {
    AdminRoleRow existing = adminMapper.findRoleAccess(roleCode);
    if (existing == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    if (existing.isSystem()) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
    List<String> normalizedPermissions = distinct(permissionCodes);
    List<String> normalizedMenus = distinct(menuIds);
    Set<String> knownPermissions = adminMapper.listPermissionCatalog().stream()
      .map(AdminPermissionRow::code).collect(java.util.stream.Collectors.toSet());
    Set<String> knownMenus = adminMapper.listMenus().stream()
      .map(AdminMenuRow::id).collect(java.util.stream.Collectors.toSet());
    if (!knownPermissions.containsAll(normalizedPermissions) || !knownMenus.containsAll(normalizedMenus)) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }

    Instant now = clock.instant();
    if (adminMapper.updateCustomRole(roleCode, name.trim(), blankToNull(description), now) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    adminMapper.deleteRolePermissions(roleCode);
    for (String permissionCode : normalizedPermissions) {
      adminMapper.insertRolePermission(UUID.randomUUID().toString(), roleCode, permissionCode, now);
    }
    adminMapper.deleteRoleMenus(roleCode);
    for (String menuId : normalizedMenus) {
      adminMapper.insertRoleMenu(UUID.randomUUID().toString(), roleCode, menuId, now);
    }
    auditAdminCommand(
      principal.accountId(), "ACCESS_ROLE_UPDATED", "ROLE", roleCode, requestId, reason,
      "UPDATED;permissions=" + normalizedPermissions.size() + ";menus=" + normalizedMenus.size(), now
    );
    return toRole(adminMapper.findRoleAccess(roleCode));
  }

  public List<AdminFeaturePayload> listAccountFeatures(AuthenticatedPrincipal principal, String accountId) {
    if (adminMapper.findAccountById(accountId) == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    return adminMapper.listAccountFeatures(accountId).stream().map(this::toFeature).toList();
  }

  @Transactional
  public AdminFeaturePayload assignAccountFeature(
    AuthenticatedPrincipal principal,
    String accountId,
    String featureCode,
    boolean enabled,
    String reason,
    String requestId
  ) {
    if (adminMapper.findAccountById(accountId) == null || !adminMapper.featureExists(featureCode)) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    Instant now = clock.instant();
    adminMapper.upsertAccountFeature(
      UUID.randomUUID().toString(), accountId, featureCode, enabled, principal.accountId(), now
    );
    auditAdminCommand(
      principal.accountId(), "ACCOUNT_FEATURE_ASSIGNED", "ACCOUNT", accountId, requestId, reason,
      "feature=" + featureCode + ";enabled=" + enabled, now
    );
    return adminMapper.listAccountFeatures(accountId).stream()
      .filter(feature -> feature.code().equals(featureCode))
      .findFirst()
      .map(this::toFeature)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
  }

  private AdminRolePayload toRole(AdminRoleRow row) {
    return new AdminRolePayload(
      row.code(), row.name(), row.description(), row.isSystem(), row.assignmentCount(),
      split(row.permissionCodes()), split(row.menuIds())
    );
  }

  private AdminRoleTemplatePayload toRoleTemplate(AdminRoleTemplateRow row) {
    return new AdminRoleTemplatePayload(
      row.code(), row.name(), row.description(), split(row.permissionCodes()), split(row.menuIds())
    );
  }

  private AdminMenuPayload toMenu(AdminMenuRow row) {
    return new AdminMenuPayload(
      row.id(), row.clientApplicationCode(), row.clientApplicationName(), row.code(), row.name(), row.path(),
      row.requiredPermissionCode()
    );
  }

  private AdminFeaturePayload toFeature(AdminFeatureRow row) {
    return new AdminFeaturePayload(
      row.code(), row.name(), row.description(), row.category(), row.defaultEnabled(),
      row.assignedEnabled(), row.enabled()
    );
  }

  private List<String> distinct(List<String> values) {
    if (values == null) return List.of();
    LinkedHashSet<String> normalized = new LinkedHashSet<>();
    values.stream().filter(java.util.Objects::nonNull).map(String::trim).filter(value -> !value.isEmpty())
      .forEach(normalized::add);
    return List.copyOf(normalized);
  }

  private List<String> split(String value) {
    return value == null || value.isBlank() ? List.of() : Arrays.stream(value.split(",")).toList();
  }

  private String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }

  private void auditAdminCommand(
    String actorAccountId,
    String action,
    String targetType,
    String targetId,
    String requestId,
    String reason,
    String outcome,
    Instant createdAt
  ) {
    adminMapper.insertAdminCommandAudit(
      UUID.randomUUID().toString(), actorAccountId, action, targetType, targetId,
      requestId, reason, outcome, createdAt
    );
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

  public record VerificationDeliveryPayload(
    String deliveryId,
    String status,
    MailDeliveryFailureClass failureClass,
    int attemptCount,
    Instant lastAttemptAt,
    String lastErrorCode,
    Instant expiresAt,
    Instant createdAt,
    Instant updatedAt
  ) {
  }

  public record VerificationDeliveryCommandPayload(String deliveryId, String status) {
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

  public record AdminTurnDiagnosticsPayload(
    String turnId,
    String generationAttemptId,
    int turnNo,
    String actionType,
    String promptVersion,
    String ruleVersion,
    boolean eventOccurred,
    Instant createdAt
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
    List<String> permissionCodes,
    List<String> menuIds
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
    List<AdminPermissionPayload> permissions,
    List<AdminRoleTemplatePayload> templates,
    List<AdminMenuPayload> menus
  ) {
  }

  public record AdminRoleTemplatePayload(
    String code,
    String name,
    String description,
    List<String> permissionCodes,
    List<String> menuIds
  ) {
  }

  public record AdminMenuPayload(
    String id,
    String clientApplicationCode,
    String clientApplicationName,
    String code,
    String name,
    String path,
    String requiredPermissionCode
  ) {
  }

  public record AdminFeaturePayload(
    String code,
    String name,
    String description,
    String category,
    boolean defaultEnabled,
    Boolean explicitAssignment,
    boolean enabled
  ) {
  }
}

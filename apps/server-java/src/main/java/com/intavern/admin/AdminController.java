package com.intavern.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.intavern.admin.AdminService.AdminAccountPayload;
import com.intavern.admin.AdminService.AdminAttemptDiagnosticsPayload;
import com.intavern.admin.AdminService.AdminAuditLogPayload;
import com.intavern.admin.AdminService.AccessCatalogPayload;
import com.intavern.admin.AdminService.AdminSessionPayload;
import com.intavern.admin.AdminService.AdminTurnDiagnosticsPayload;
import com.intavern.admin.AdminService.VerificationDeliveryPayload;
import com.intavern.admin.AdminService.VerificationDeliveryCommandPayload;
import com.intavern.admin.AdminService.AdminRolePayload;
import com.intavern.admin.AdminService.AdminFeaturePayload;
import com.intavern.auth.AccountMailDeliveryReconciliationService.Decision;
import com.intavern.auth.AccountMailDeliveryReconciliationService.EvidenceSource;
import com.intavern.auth.AccountMailDeliveryReconciliationService.MailDeliveryReconciliationResult;
import com.intavern.auth.persistence.AccountMailDeliveryAdminRecord;
import com.intavern.admin.persistence.AdminAdventureRecord;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.api.PageResponse;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.security.AuthenticatedPrincipal;
import com.intavern.security.CurrentUserContext;
import com.intavern.security.PermissionCatalog;
import com.intavern.security.PrivilegedActionGuard;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {

  private final AdminService adminService;
  private final AdminGenerationSupportService generationSupportService;
  private final PrivilegedActionGuard privilegedActionGuard;
  private final ApiResponseFactory responses;

  @Autowired
  public AdminController(
    AdminService adminService,
    AdminGenerationSupportService generationSupportService,
    PrivilegedActionGuard privilegedActionGuard,
    ApiResponseFactory responses
  ) {
    this.adminService = adminService;
    this.generationSupportService = generationSupportService;
    this.privilegedActionGuard = privilegedActionGuard;
    this.responses = responses;
  }

  AdminController(AdminService adminService, ApiResponseFactory responses) {
    this(adminService, null, null, responses);
  }

  @GetMapping("/accounts")
  @SaCheckPermission(PermissionCatalog.ACCOUNT_READ)
  public ApiResponse<PageResponse<AdminAccountPayload>> accounts(
    @RequestParam(defaultValue = "1") int page,
    @RequestParam(defaultValue = "20") int limit,
    HttpServletRequest request
  ) {
    return responses.ok(adminService.listAccounts(principal(), page, limit), traceId(request));
  }

  @GetMapping("/adventures")
  @SaCheckPermission(PermissionCatalog.ADVENTURE_READ)
  public ApiResponse<PageResponse<AdminAdventureRecord>> adventures(
    @RequestParam(defaultValue = "1") int page,
    @RequestParam(defaultValue = "20") int limit,
    HttpServletRequest request
  ) {
    return responses.ok(adminService.listAdventures(principal(), page, limit), traceId(request));
  }

  @GetMapping("/adventures/{adventureId}")
  @SaCheckPermission(PermissionCatalog.ADVENTURE_READ)
  public ApiResponse<AdminAdventureRecord> adventure(
    @PathVariable String adventureId,
    HttpServletRequest request
  ) {
    return responses.ok(adminService.getAdventure(principal(), adventureId), traceId(request));
  }

  @PutMapping("/accounts/{accountId}/roles/{roleCode}")
  @SaCheckPermission(PermissionCatalog.ACCESS_ROLE_ASSIGN)
  public ApiResponse<AdminAccountPayload> assignRole(
    @PathVariable String accountId,
    @PathVariable String roleCode,
    @Valid @RequestBody AccountSupportRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(
      adminService.assignRole(principal(), accountId, roleCode, body.reason(), traceId(request)),
      traceId(request)
    );
  }

  @DeleteMapping("/accounts/{accountId}/roles/{roleCode}")
  @SaCheckPermission(PermissionCatalog.ACCESS_ROLE_ASSIGN)
  public ApiResponse<AdminAccountPayload> revokeRole(
    @PathVariable String accountId,
    @PathVariable String roleCode,
    @Valid @RequestBody AccountSupportRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(
      adminService.revokeRole(principal(), accountId, roleCode, body.reason(), traceId(request)),
      traceId(request)
    );
  }

  @PostMapping("/accounts/{accountId}/disable")
  @SaCheckPermission(PermissionCatalog.ACCOUNT_SUPPORT_MANAGE)
  public ApiResponse<AdminAccountPayload> disableAccount(
    @PathVariable String accountId,
    @Valid @RequestBody AccountSupportRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(
      adminService.disableAccount(principal(), accountId, body.reason(), traceId(request)),
      traceId(request)
    );
  }

  @PostMapping("/accounts/{accountId}/restore")
  @SaCheckPermission(PermissionCatalog.ACCOUNT_SUPPORT_MANAGE)
  public ApiResponse<AdminAccountPayload> restoreAccount(
    @PathVariable String accountId,
    @Valid @RequestBody AccountSupportRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(
      adminService.restoreAccount(principal(), accountId, body.reason(), traceId(request)),
      traceId(request)
    );
  }

  @GetMapping("/accounts/{accountId}/verification-deliveries")
  @SaCheckPermission(PermissionCatalog.ACCOUNT_SUPPORT_MANAGE)
  public ApiResponse<List<VerificationDeliveryPayload>> verificationDeliveries(
    @PathVariable String accountId,
    HttpServletRequest request
  ) {
    return responses.ok(adminService.listVerificationDeliveries(principal(), accountId), traceId(request));
  }

  @PostMapping("/accounts/{accountId}/verification-deliveries")
  @SaCheckPermission(PermissionCatalog.ACCOUNT_SUPPORT_MANAGE)
  public ApiResponse<VerificationDeliveryCommandPayload> resendVerification(
    @PathVariable String accountId,
    @Valid @RequestBody AccountSupportRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(
      adminService.resendVerification(principal(), accountId, body.reason(), traceId(request)),
      traceId(request)
    );
  }

  @GetMapping("/accounts/{accountId}/mail-deliveries")
  @SaCheckPermission({PermissionCatalog.ACCOUNT_READ, PermissionCatalog.ACCOUNT_SUPPORT_MANAGE})
  public ApiResponse<List<AccountMailDeliveryAdminRecord>> mailDeliveries(
    @PathVariable String accountId,
    HttpServletRequest request
  ) {
    return responses.ok(adminService.listMailDeliveries(principal(), accountId), traceId(request));
  }

  @PostMapping("/accounts/{accountId}/mail-deliveries/{deliveryId}/reconciliation")
  @SaCheckPermission({
    PermissionCatalog.ACCOUNT_READ,
    PermissionCatalog.ACCOUNT_SUPPORT_MANAGE,
    PermissionCatalog.ACCOUNT_MAIL_RECONCILIATION_MANAGE
  })
  public ApiResponse<MailDeliveryReconciliationResult> reconcileMailDelivery(
    @PathVariable String accountId,
    @PathVariable String deliveryId,
    @Valid @RequestBody MailDeliveryReconciliationRequest body,
    HttpServletRequest request
  ) {
    privilegedActionGuard.requireRecentPasswordStepUp();
    String traceId = traceId(request);
    return responses.ok(
      adminService.reconcileMailDelivery(
        principal(),
        accountId,
        deliveryId,
        body.decision(),
        body.evidenceSource(),
        body.evidenceReference(),
        body.reason(),
        traceId
      ),
      traceId
    );
  }

  @GetMapping("/adventures/{adventureId}/attempts")
  @SaCheckPermission(PermissionCatalog.ADVENTURE_READ)
  public ApiResponse<List<AdminAttemptDiagnosticsPayload>> adventureAttempts(
    @PathVariable String adventureId,
    HttpServletRequest request
  ) {
    return responses.ok(adminService.listAdventureAttempts(principal(), adventureId), traceId(request));
  }

  @GetMapping("/adventures/{adventureId}/turns")
  @SaCheckPermission(PermissionCatalog.ADVENTURE_READ)
  public ApiResponse<List<AdminTurnDiagnosticsPayload>> adventureTurns(
    @PathVariable String adventureId,
    HttpServletRequest request
  ) {
    return responses.ok(adminService.listAdventureTurns(principal(), adventureId), traceId(request));
  }

  @PostMapping("/adventures/{adventureId}/attempts/by-command/{commandId}/cancellation")
  @SaCheckPermission(PermissionCatalog.ACCOUNT_SUPPORT_MANAGE)
  public ApiResponse<AdminAttemptDiagnosticsPayload> cancelAdventureAttempt(
    @PathVariable String adventureId,
    @PathVariable String commandId,
    @Valid @RequestBody AccountSupportRequest body,
    HttpServletRequest request
  ) {
    String traceId = traceId(request);
    return responses.ok(generationSupportService.cancelAttempt(
      principal(), adventureId, commandId, body.reason(), traceId
    ), traceId);
  }

  @GetMapping("/accounts/{accountId}/sessions")
  @SaCheckPermission(PermissionCatalog.ACCOUNT_SUPPORT_MANAGE)
  public ApiResponse<List<AdminSessionPayload>> accountSessions(
    @PathVariable String accountId,
    HttpServletRequest request
  ) {
    return responses.ok(adminService.listAccountSessions(principal(), accountId), traceId(request));
  }

  @PostMapping("/accounts/{accountId}/sessions/{sessionId}/revoke")
  @SaCheckPermission(PermissionCatalog.ACCOUNT_SUPPORT_MANAGE)
  public ApiResponse<AdminSessionPayload> revokeAccountSession(
    @PathVariable String accountId,
    @PathVariable String sessionId,
    @Valid @RequestBody AccountSupportRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(
      adminService.revokeSession(principal(), accountId, sessionId, body.reason(), traceId(request)),
      traceId(request)
    );
  }

  @GetMapping("/access/catalog")
  @SaCheckPermission(PermissionCatalog.ACCESS_ROLE_ASSIGN)
  public ApiResponse<AccessCatalogPayload> accessCatalog(HttpServletRequest request) {
    return responses.ok(adminService.accessCatalog(principal()), traceId(request));
  }

  @PostMapping("/access/roles")
  @SaCheckPermission(PermissionCatalog.ACCESS_ROLE_ASSIGN)
  public ApiResponse<AdminRolePayload> createRole(
    @Valid @RequestBody CreateRoleRequest body,
    HttpServletRequest request
  ) {
    String traceId = traceId(request);
    return responses.ok(adminService.createCustomRole(
      principal(), body.code(), body.name(), body.description(), body.templateCode(), body.reason(), traceId
    ), traceId);
  }

  @PutMapping("/access/roles/{roleCode}")
  @SaCheckPermission(PermissionCatalog.ACCESS_ROLE_ASSIGN)
  public ApiResponse<AdminRolePayload> updateRole(
    @PathVariable String roleCode,
    @Valid @RequestBody UpdateRoleRequest body,
    HttpServletRequest request
  ) {
    String traceId = traceId(request);
    return responses.ok(adminService.updateCustomRole(
      principal(), roleCode, body.name(), body.description(), body.permissionCodes(), body.menuIds(),
      body.reason(), traceId
    ), traceId);
  }

  @GetMapping("/accounts/{accountId}/features")
  @SaCheckPermission(PermissionCatalog.FEATURE_MANAGE)
  public ApiResponse<List<AdminFeaturePayload>> accountFeatures(
    @PathVariable String accountId,
    HttpServletRequest request
  ) {
    return responses.ok(adminService.listAccountFeatures(principal(), accountId), traceId(request));
  }

  @PutMapping("/accounts/{accountId}/features/{featureCode}")
  @SaCheckPermission(PermissionCatalog.FEATURE_MANAGE)
  public ApiResponse<AdminFeaturePayload> assignAccountFeature(
    @PathVariable String accountId,
    @PathVariable String featureCode,
    @Valid @RequestBody FeatureAssignmentRequest body,
    HttpServletRequest request
  ) {
    String traceId = traceId(request);
    return responses.ok(adminService.assignAccountFeature(
      principal(), accountId, featureCode, body.enabled(), body.reason(), traceId
    ), traceId);
  }

  @GetMapping("/audit-logs")
  @SaCheckPermission(PermissionCatalog.AUDIT_READ)
  public ApiResponse<PageResponse<AdminAuditLogPayload>> auditLogs(
    @RequestParam(required = false) String actor,
    @RequestParam(required = false) String action,
    @RequestParam(required = false) String target,
    @RequestParam(required = false) String from,
    @RequestParam(required = false) String to,
    @RequestParam(defaultValue = "1") int page,
    @RequestParam(defaultValue = "20") int limit,
    HttpServletRequest request
  ) {
    return responses.ok(
      adminService.listAuditLogs(
        principal(), actor, action, target, parseInstant(from), parseInstant(to), page, limit
      ),
      traceId(request)
    );
  }

  private Instant parseInstant(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return Instant.parse(value);
    } catch (DateTimeParseException ex) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
  }

  private AuthenticatedPrincipal principal() {
    return CurrentUserContext.require();
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }

  public record AccountSupportRequest(@NotBlank @Size(max = 500) String reason) {
  }

  public record MailDeliveryReconciliationRequest(
    @NotNull Decision decision,
    @NotNull EvidenceSource evidenceSource,
    @NotBlank @Size(max = 500) String evidenceReference,
    @NotBlank @Size(max = 500) String reason
  ) {
  }

  public record CreateRoleRequest(
    @NotBlank @Pattern(regexp = "[A-Za-z][A-Za-z0-9_]{2,31}") String code,
    @NotBlank @Size(max = 80) String name,
    @Size(max = 500) String description,
    String templateCode,
    @NotBlank @Size(max = 500) String reason
  ) {
  }

  public record UpdateRoleRequest(
    @NotBlank @Size(max = 80) String name,
    @Size(max = 500) String description,
    @NotNull @Size(max = 100) List<String> permissionCodes,
    @NotNull @Size(max = 100) List<String> menuIds,
    @NotBlank @Size(max = 500) String reason
  ) {
  }

  public record FeatureAssignmentRequest(
    @NotNull Boolean enabled,
    @NotBlank @Size(max = 500) String reason
  ) {
  }
}

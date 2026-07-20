package com.intavern.quota;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.quota.QuotaGovernanceService.AssignmentCommand;
import com.intavern.quota.QuotaGovernanceService.CreateRevisionCommand;
import com.intavern.quota.QuotaGovernanceService.MigrationCommand;
import com.intavern.quota.QuotaGovernanceService.QuotaPlanRevisionView;
import com.intavern.quota.persistence.QuotaAssignmentRow;
import com.intavern.security.CurrentUserContext;
import com.intavern.security.PermissionCatalog;
import com.intavern.security.PrivilegedActionGuard;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/quota-governance")
public class QuotaGovernanceController {

  private final QuotaGovernanceService service;
  private final ApiResponseFactory responses;
  private final PrivilegedActionGuard privilegedActionGuard;

  public QuotaGovernanceController(
    QuotaGovernanceService service,
    ApiResponseFactory responses,
    PrivilegedActionGuard privilegedActionGuard
  ) {
    this.service = service;
    this.responses = responses;
    this.privilegedActionGuard = privilegedActionGuard;
  }

  @GetMapping("/plans")
  @SaCheckPermission(PermissionCatalog.QUOTA_PLAN_READ)
  public ApiResponse<List<QuotaPlanRevisionView>> plans(HttpServletRequest request) {
    return responses.ok(service.listRevisions(), traceId(request));
  }

  @PostMapping("/plans/{planCode}/revisions")
  @SaCheckPermission(PermissionCatalog.QUOTA_PLAN_CREATE)
  public ApiResponse<QuotaPlanRevisionView> createRevision(
    @PathVariable String planCode,
    @Valid @RequestBody CreateRevisionRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(service.createDraft(
      planCode,
      new CreateRevisionCommand(
        body.planName(), body.dailyTurnLimit(), body.dailyTokenLimit(), body.maxCharacterCount(),
        body.maxActiveAdventureCount(), body.canUploadCustomWorld(), body.eligibleModelProfileCodes(),
        body.limits().stream().map(limit -> new QuotaGovernanceService.LimitCommand(
          limit.metric(), limit.windowUnit(), limit.windowSize(), limit.limitAmount()
        )).toList(), body.reason()
      ),
      actor(),
      traceId(request)
    ), traceId(request));
  }

  @PostMapping("/revisions/{revisionId}/validate")
  @SaCheckPermission(PermissionCatalog.QUOTA_PLAN_VALIDATE)
  public ApiResponse<QuotaPlanRevisionView> validate(
    @PathVariable String revisionId,
    @Valid @RequestBody ReasonRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(service.validate(revisionId, body.reason(), actor(), traceId(request)), traceId(request));
  }

  @PostMapping("/revisions/{revisionId}/activate")
  @SaCheckPermission(PermissionCatalog.QUOTA_PLAN_ACTIVATE)
  public ApiResponse<QuotaPlanRevisionView> activate(
    @PathVariable String revisionId,
    @Valid @RequestBody ReasonRequest body,
    HttpServletRequest request
  ) {
    privilegedActionGuard.requireRecentPasswordStepUp();
    return responses.ok(service.activate(
      revisionId,
      body.reason(),
      actor(),
      traceId(request),
      StpUtil.hasPermission(PermissionCatalog.QUOTA_PLAN_RETIRE)
    ), traceId(request));
  }

  @PostMapping("/revisions/{revisionId}/retire")
  @SaCheckPermission(PermissionCatalog.QUOTA_PLAN_RETIRE)
  public ApiResponse<QuotaPlanRevisionView> retire(
    @PathVariable String revisionId,
    @Valid @RequestBody ReasonRequest body,
    HttpServletRequest request
  ) {
    privilegedActionGuard.requireRecentPasswordStepUp();
    return responses.ok(service.retire(revisionId, body.reason(), actor(), traceId(request)), traceId(request));
  }

  @PostMapping("/revisions/{revisionId}/reactivate")
  @SaCheckPermission(PermissionCatalog.QUOTA_PLAN_REACTIVATE)
  public ApiResponse<QuotaPlanRevisionView> reactivate(
    @PathVariable String revisionId,
    @Valid @RequestBody ReasonRequest body,
    HttpServletRequest request
  ) {
    privilegedActionGuard.requireRecentPasswordStepUp();
    return responses.ok(service.reactivate(
      revisionId,
      body.reason(),
      actor(),
      traceId(request),
      StpUtil.hasPermission(PermissionCatalog.QUOTA_PLAN_RETIRE)
    ), traceId(request));
  }

  @GetMapping("/accounts/{accountId}/assignments")
  @SaCheckPermission(PermissionCatalog.QUOTA_ASSIGNMENT_READ)
  public ApiResponse<List<QuotaAssignmentRow>> assignments(
    @PathVariable String accountId,
    HttpServletRequest request
  ) {
    return responses.ok(service.listAssignments(accountId), traceId(request));
  }

  @PostMapping("/accounts/{accountId}/assignments")
  @SaCheckPermission(PermissionCatalog.QUOTA_ASSIGNMENT_CREATE)
  public ApiResponse<QuotaAssignmentRow> createAssignment(
    @PathVariable String accountId,
    @Valid @RequestBody AssignmentRequest body,
    HttpServletRequest request
  ) {
    privilegedActionGuard.requireRecentPasswordStepUp();
    return responses.ok(service.createAssignment(
      accountId,
      new AssignmentCommand(body.quotaPlanRevisionId(), body.effectiveFrom(), body.effectiveTo(), body.reason()),
      actor(),
      traceId(request)
    ), traceId(request));
  }

  @PostMapping("/accounts/{accountId}/migrations")
  @SaCheckPermission(PermissionCatalog.QUOTA_ASSIGNMENT_MIGRATE)
  public ApiResponse<QuotaAssignmentRow> migrate(
    @PathVariable String accountId,
    @Valid @RequestBody MigrationRequest body,
    HttpServletRequest request
  ) {
    privilegedActionGuard.requireRecentPasswordStepUp();
    return responses.ok(service.scheduleMigration(
      accountId,
      new MigrationCommand(body.quotaPlanRevisionId(), body.effectiveFrom(), body.reason()),
      actor(),
      traceId(request)
    ), traceId(request));
  }

  private String actor() {
    return CurrentUserContext.require().accountId();
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }

  public record LimitRequest(
    @NotBlank String metric,
    @NotBlank String windowUnit,
    int windowSize,
    long limitAmount
  ) {
  }

  public record CreateRevisionRequest(
    @NotBlank @Size(max = 100) String planName,
    int dailyTurnLimit,
    int dailyTokenLimit,
    int maxCharacterCount,
    int maxActiveAdventureCount,
    boolean canUploadCustomWorld,
    @NotNull List<@NotBlank String> eligibleModelProfileCodes,
    @NotNull List<@Valid LimitRequest> limits,
    @NotBlank @Size(max = 500) String reason
  ) {
  }

  public record ReasonRequest(@NotBlank @Size(max = 500) String reason) {
  }

  public record AssignmentRequest(
    @NotBlank String quotaPlanRevisionId,
    @NotNull Instant effectiveFrom,
    Instant effectiveTo,
    @NotBlank @Size(max = 500) String reason
  ) {
  }

  public record MigrationRequest(
    @NotBlank String quotaPlanRevisionId,
    @NotNull Instant effectiveFrom,
    @NotBlank @Size(max = 500) String reason
  ) {
  }
}

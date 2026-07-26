package com.intavern.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.intavern.admin.AdminOperationsService.AccountMailJobDiagnosticsPayload;
import com.intavern.auth.persistence.AccountMailDeliveryAdminRecord;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.security.PermissionCatalog;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/operations")
public class AdminOperationsController {

  private final AdminOperationsService operations;
  private final ApiResponseFactory responses;

  public AdminOperationsController(
    AdminOperationsService operations,
    ApiResponseFactory responses
  ) {
    this.operations = operations;
    this.responses = responses;
  }

  @GetMapping("/account-mail-jobs")
  @SaCheckPermission(PermissionCatalog.JOB_DIAGNOSTICS_READ)
  public ApiResponse<AccountMailJobDiagnosticsPayload> accountMailJobDiagnostics(
    HttpServletRequest request
  ) {
    return responses.ok(operations.accountMailJobDiagnostics(), traceId(request));
  }

  @GetMapping("/account-mail-jobs/reconciliation-required")
  @SaCheckPermission(PermissionCatalog.JOB_DIAGNOSTICS_READ)
  public ApiResponse<List<AccountMailDeliveryAdminRecord>> reconciliationRequired(
    @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit,
    HttpServletRequest request
  ) {
    return responses.ok(operations.reconciliationRequired(limit), traceId(request));
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }
}

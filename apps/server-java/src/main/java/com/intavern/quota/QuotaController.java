package com.intavern.quota;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.quota.QuotaService.QuotaSummary;
import com.intavern.quota.persistence.QuotaAdjustmentRecord;
import com.intavern.security.CurrentUserContext;
import com.intavern.security.PermissionCatalog;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Clock;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class QuotaController {

  private final QuotaService quotaService;
  private final ApiResponseFactory responses;
  private final Clock clock;

  public QuotaController(QuotaService quotaService, ApiResponseFactory responses, Clock clock) {
    this.quotaService = quotaService;
    this.responses = responses;
    this.clock = clock;
  }

  @GetMapping("/account/me/quota")
  @SaCheckPermission(PermissionCatalog.QUOTA_USAGE_READ)
  public ApiResponse<QuotaSummary> mine(HttpServletRequest request) {
    return responses.ok(
      quotaService.summary(CurrentUserContext.require().accountId(), clock.instant()),
      traceId(request)
    );
  }

  @GetMapping("/admin/accounts/{accountId}/quota")
  @SaCheckPermission(PermissionCatalog.ACCOUNT_READ)
  public ApiResponse<QuotaSummary> account(
    @PathVariable String accountId,
    HttpServletRequest request
  ) {
    return responses.ok(quotaService.summary(accountId, clock.instant()), traceId(request));
  }

  @PostMapping("/admin/accounts/{accountId}/quota-adjustments")
  @SaCheckPermission(PermissionCatalog.QUOTA_ADJUSTMENT_CREATE)
  public ApiResponse<QuotaAdjustmentRecord> adjust(
    @PathVariable String accountId,
    @Valid @RequestBody AdjustmentRequest body,
    HttpServletRequest request
  ) {
    Instant now = clock.instant();
    String requestId = traceId(request);
    return responses.ok(quotaService.appendAdjustment(AppendQuotaAdjustmentCommand.fromExternal(
      accountId,
      body.metric(),
      body.amount(),
      body.reason(),
      body.relatedAttemptId(),
      body.effectiveFrom(),
      body.effectiveTo(),
      CurrentUserContext.require().accountId(),
      requestId,
      now
    )), requestId);
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }

  public record AdjustmentRequest(
    @NotBlank String metric,
    long amount,
    @NotBlank String reason,
    String relatedAttemptId,
    @NotNull Instant effectiveFrom,
    Instant effectiveTo
  ) {
  }
}

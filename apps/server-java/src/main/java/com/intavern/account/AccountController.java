package com.intavern.account;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.intavern.account.AccountService.AccountProfilePayload;
import com.intavern.account.AccountService.UsagePayload;
import com.intavern.account.dto.UpdateProfileRequest;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.security.CurrentUserContext;
import com.intavern.security.PermissionCatalog;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/account/me")
public class AccountController {

  private final AccountService accountService;
  private final ApiResponseFactory responses;

  public AccountController(AccountService accountService, ApiResponseFactory responses) {
    this.accountService = accountService;
    this.responses = responses;
  }

  @GetMapping
  @SaCheckPermission(PermissionCatalog.AUTH_ME_READ)
  public ApiResponse<AccountProfilePayload> account(HttpServletRequest request) {
    return responses.ok(accountService.getAccount(CurrentUserContext.require().accountId()), traceId(request));
  }

  @PatchMapping
  @SaCheckPermission(PermissionCatalog.ACCOUNT_PROFILE_UPDATE)
  public ApiResponse<AccountProfilePayload> updateAccount(
    @RequestBody UpdateProfileRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(
      accountService.updateProfile(CurrentUserContext.require().accountId(), body),
      traceId(request)
    );
  }

  @GetMapping("/usage")
  @SaCheckPermission(PermissionCatalog.QUOTA_USAGE_READ)
  public ApiResponse<UsagePayload> usage(HttpServletRequest request) {
    return responses.ok(accountService.todayUsage(CurrentUserContext.require().accountId()), traceId(request));
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }
}

package com.intavern.user;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.api.PageResponse;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.security.AuthenticatedPrincipal;
import com.intavern.security.CurrentUserContext;
import com.intavern.security.PermissionCatalog;
import com.intavern.user.UserService.SaveSummaryPayload;
import com.intavern.user.UserService.UsagePayload;
import com.intavern.user.UserService.UserPayload;
import com.intavern.user.dto.UpdateProfileRequest;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
public class UserController {

  private final UserService userService;
  private final ApiResponseFactory responses;

  public UserController(UserService userService, ApiResponseFactory responses) {
    this.userService = userService;
    this.responses = responses;
  }

  @GetMapping("/me")
  @SaCheckPermission(PermissionCatalog.AUTH_ME_READ)
  public ApiResponse<UserPayload> me(HttpServletRequest request) {
    AuthenticatedPrincipal principal = CurrentUserContext.require();
    return responses.ok(userService.getMe(principal.userId()), traceId(request));
  }

  @PatchMapping("/me")
  @SaCheckPermission(PermissionCatalog.ACCOUNT_PROFILE_UPDATE)
  public ApiResponse<UserPayload> updateMe(@RequestBody UpdateProfileRequest body, HttpServletRequest request) {
    AuthenticatedPrincipal principal = CurrentUserContext.require();
    return responses.ok(userService.updateProfile(principal.userId(), body), traceId(request));
  }

  @GetMapping("/me/usage")
  @SaCheckPermission(PermissionCatalog.QUOTA_USAGE_READ)
  public ApiResponse<UsagePayload> usage(HttpServletRequest request) {
    AuthenticatedPrincipal principal = CurrentUserContext.require();
    return responses.ok(userService.todayUsage(principal.userId()), traceId(request));
  }

  @GetMapping("/{userId}/saves")
  @SaCheckPermission(PermissionCatalog.GAME_SESSION_READ)
  public ApiResponse<PageResponse<SaveSummaryPayload>> saves(
    @PathVariable String userId,
    @RequestParam(defaultValue = "1") int page,
    @RequestParam(defaultValue = "20") int limit,
    HttpServletRequest request
  ) {
    AuthenticatedPrincipal principal = CurrentUserContext.require();
    if (!principal.userId().equals(userId)) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
    return responses.ok(userService.listSaves(userId, page, limit), traceId(request));
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }
}

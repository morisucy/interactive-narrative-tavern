package com.intavern.user;

import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.PageResponse;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.security.AuthenticatedPrincipal;
import com.intavern.security.CurrentUserContext;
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

  public UserController(UserService userService) {
    this.userService = userService;
  }

  @GetMapping("/me")
  public ApiResponse<UserPayload> me(HttpServletRequest request) {
    AuthenticatedPrincipal principal = CurrentUserContext.require();
    return ApiResponse.ok(userService.getMe(principal.userId()), traceId(request));
  }

  @PatchMapping("/me")
  public ApiResponse<UserPayload> updateMe(@RequestBody UpdateProfileRequest body, HttpServletRequest request) {
    AuthenticatedPrincipal principal = CurrentUserContext.require();
    return ApiResponse.ok(userService.updateProfile(principal.userId(), body), traceId(request));
  }

  @GetMapping("/me/usage")
  public ApiResponse<UsagePayload> usage(HttpServletRequest request) {
    AuthenticatedPrincipal principal = CurrentUserContext.require();
    return ApiResponse.ok(userService.todayUsage(principal.userId()), traceId(request));
  }

  @GetMapping("/{userId}/saves")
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
    return ApiResponse.ok(userService.listSaves(userId, page, limit), traceId(request));
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }
}

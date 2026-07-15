package com.intavern.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.intavern.admin.AdminService.DeleteSessionResponse;
import com.intavern.admin.persistence.AdminSessionRecord;
import com.intavern.admin.persistence.AdminUserRecord;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.api.PageResponse;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.security.AuthenticatedPrincipal;
import com.intavern.security.CurrentUserContext;
import com.intavern.security.PermissionCatalog;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

  private final AdminService adminService;
  private final ApiResponseFactory responses;

  public AdminController(AdminService adminService, ApiResponseFactory responses) {
    this.adminService = adminService;
    this.responses = responses;
  }

  @GetMapping("/users")
  @SaCheckPermission(PermissionCatalog.USER_READ)
  public ApiResponse<PageResponse<AdminUserRecord>> users(
    @RequestParam(defaultValue = "1") int page,
    @RequestParam(defaultValue = "20") int limit,
    HttpServletRequest request
  ) {
    return responses.ok(adminService.listUsers(principal(), page, limit), traceId(request));
  }

  @GetMapping("/sessions")
  @SaCheckPermission(PermissionCatalog.GAME_SESSION_READ)
  public ApiResponse<PageResponse<AdminSessionRecord>> sessions(
    @RequestParam(defaultValue = "1") int page,
    @RequestParam(defaultValue = "20") int limit,
    HttpServletRequest request
  ) {
    return responses.ok(adminService.listSessions(principal(), page, limit), traceId(request));
  }

  @PatchMapping("/users/{id}/role")
  @SaCheckPermission(PermissionCatalog.USER_MANAGE)
  public ApiResponse<AdminUserRecord> updateUserRole(
    @PathVariable String id,
    @RequestBody Map<String, String> body,
    HttpServletRequest request
  ) {
    return responses.ok(adminService.updateUserRole(principal(), id, body == null ? null : body.get("role")), traceId(request));
  }

  @DeleteMapping("/sessions/{id}")
  @SaCheckPermission(PermissionCatalog.GAME_SESSION_MANAGE)
  public ApiResponse<DeleteSessionResponse> deleteSession(@PathVariable String id, HttpServletRequest request) {
    return responses.ok(adminService.deleteSession(principal(), id), traceId(request));
  }

  private AuthenticatedPrincipal principal() {
    return CurrentUserContext.require();
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }
}

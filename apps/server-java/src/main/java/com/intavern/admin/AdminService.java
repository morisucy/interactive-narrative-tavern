package com.intavern.admin;

import com.intavern.admin.persistence.AdminMapper;
import com.intavern.admin.persistence.AdminSessionRecord;
import com.intavern.admin.persistence.AdminUserRecord;
import com.intavern.common.api.PageResponse;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.security.AuthenticatedPrincipal;
import java.time.Clock;
import java.util.List;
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

  public PageResponse<AdminUserRecord> listUsers(AuthenticatedPrincipal principal, int page, int limit) {
    requireAdmin(principal);
    Pagination pagination = normalize(page, limit);
    return new PageResponse<>(
      adminMapper.listUsers(pagination.limit(), pagination.offset()),
      adminMapper.countUsers(),
      pagination.page(),
      pagination.limit()
    );
  }

  public PageResponse<AdminSessionRecord> listSessions(AuthenticatedPrincipal principal, int page, int limit) {
    requireAdmin(principal);
    Pagination pagination = normalize(page, limit);
    return new PageResponse<>(
      adminMapper.listSessions(pagination.limit(), pagination.offset()),
      adminMapper.countSessions(),
      pagination.page(),
      pagination.limit()
    );
  }

  @Transactional
  public AdminUserRecord updateUserRole(AuthenticatedPrincipal principal, String userId, String role) {
    requireAdmin(principal);
    if (!"USER".equals(role) && !"ADMIN".equals(role)) {
      throw new BusinessException(ErrorCode.BAD_REQUEST);
    }

    AdminUserRecord existing = adminMapper.findUserById(userId);
    if (existing == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    if ("ADMIN".equals(existing.role()) && "USER".equals(role) && adminMapper.countAdmins() <= 1) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }

    adminMapper.updateUserRole(userId, role, clock.instant());
    return adminMapper.findUserById(userId);
  }

  @Transactional
  public DeleteSessionResponse deleteSession(AuthenticatedPrincipal principal, String sessionId) {
    requireAdmin(principal);
    if (!adminMapper.sessionExists(sessionId)) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    adminMapper.deleteSession(sessionId);
    return new DeleteSessionResponse(true, sessionId);
  }

  private void requireAdmin(AuthenticatedPrincipal principal) {
    List<String> roles = principal.capabilities().roles();
    List<String> permissions = principal.capabilities().permissionCodes();
    if (!roles.contains("ADMIN") && !permissions.contains("user.manage") && !permissions.contains("game.session.manage")) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
  }

  private Pagination normalize(int page, int limit) {
    int normalizedPage = Math.max(1, page);
    int normalizedLimit = Math.max(1, Math.min(limit, 100));
    return new Pagination(normalizedPage, normalizedLimit, (normalizedPage - 1) * normalizedLimit);
  }

  private record Pagination(int page, int limit, int offset) {
  }

  public record DeleteSessionResponse(boolean ok, String sessionId) {
  }
}

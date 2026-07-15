package com.intavern.admin;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.intavern.admin.persistence.AdminMapper;
import com.intavern.admin.persistence.AdminSessionRecord;
import com.intavern.admin.persistence.AdminUserRecord;
import com.intavern.auth.model.AuthPayloads.CapabilitiesPayload;
import com.intavern.auth.model.AuthPayloads.ProfilePayload;
import com.intavern.auth.model.AuthPayloads.SessionPayload;
import com.intavern.auth.model.AuthPayloads.UserPayload;
import com.intavern.common.error.GlobalExceptionHandler;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.security.AuthenticatedPrincipal;
import com.intavern.security.CurrentUserContext;
import jakarta.servlet.Filter;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class AdminControllerTest {

  @Test
  void adminUsersRejectsNonAdmin() throws Exception {
    MockMvc mockMvc = mockMvc("user-tester", "TESTER");

    mockMvc.perform(get("/api/admin/users"))
      .andExpect(status().isForbidden())
      .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  @Test
  void invalidRoleIsRejectedBeforeUpdate() throws Exception {
    MockMvc mockMvc = mockMvc("user-admin", "ADMIN");

    mockMvc.perform(patch("/api/admin/users/user-tester/role")
        .contentType(MediaType.APPLICATION_JSON)
        .content("""
          {"role":"ROOT"}
          """))
      .andExpect(status().isBadRequest())
      .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
  }

  @Test
  void adminCanListAndDeleteSessions() throws Exception {
    MockMvc mockMvc = mockMvc("user-admin", "ADMIN");

    mockMvc.perform(get("/api/admin/users?page=1&limit=20"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.items[0].id").value("user-tester"))
      .andExpect(jsonPath("$.data.total").value(1));

    mockMvc.perform(get("/api/admin/sessions?page=1&limit=20"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.items[0].id").value("session-1"))
      .andExpect(jsonPath("$.data.items[0].turnCount").value(3));

    mockMvc.perform(delete("/api/admin/sessions/session-1"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.ok").value(true))
      .andExpect(jsonPath("$.data.sessionId").value("session-1"));
  }

  private MockMvc mockMvc(String userId, String role) {
    Clock clock = Clock.fixed(Instant.parse("2026-07-09T12:00:00Z"), ZoneOffset.UTC);
    AdminService adminService = new AdminService(new FakeAdminMapper(), clock);
    ApiResponseFactory responses = new ApiResponseFactory(
      clock
    );
    return MockMvcBuilders
      .standaloneSetup(new AdminController(adminService, responses))
      .setControllerAdvice(new GlobalExceptionHandler(responses))
      .addFilters(new TraceIdFilter(), currentUserFilter(userId, role))
      .build();
  }

  private Filter currentUserFilter(String userId, String role) {
    return (request, response, chain) -> {
      List<String> permissions = "ADMIN".equals(role)
        ? List.of("user.read", "user.manage", "game.session.read", "game.session.manage")
        : List.of("auth.me.read", "game.play");
      CurrentUserContext.set(new AuthenticatedPrincipal(
        userId,
        new SessionPayload("session", Instant.parse("2026-07-10T00:00:00Z"), Instant.parse("2026-07-09T00:00:00Z")),
        new UserPayload(userId, userId + "@example.com", userId, role, "ACTIVE", new ProfilePayload(userId, "zh-CN", "Asia/Shanghai")),
        new CapabilitiesPayload(List.of(role), permissions, Map.of("admin.portal", true), List.of("admin.portal"), null, List.of())
      ));
      try {
        chain.doFilter(request, response);
      } finally {
        CurrentUserContext.clear();
      }
    };
  }

  private static final class FakeAdminMapper implements AdminMapper {

    @Override
    public long countUsers() {
      return 1;
    }

    @Override
    public List<AdminUserRecord> listUsers(int limit, int offset) {
      return List.of(new AdminUserRecord("user-tester", "tester@example.com", "tester", "TESTER", Instant.parse("2026-07-01T00:00:00Z"), null));
    }

    @Override
    public AdminUserRecord findUserById(String userId) {
      return new AdminUserRecord(userId, userId + "@example.com", userId, "USER", Instant.parse("2026-07-01T00:00:00Z"), null);
    }

    @Override
    public long countAdmins() {
      return 2;
    }

    @Override
    public void updateUserRole(String userId, String role, Instant updatedAt) {
    }

    @Override
    public long countSessions() {
      return 1;
    }

    @Override
    public List<AdminSessionRecord> listSessions(int limit, int offset) {
      return List.of(new AdminSessionRecord("session-1", "user-tester", "ACTIVE", 3, Instant.parse("2026-07-01T00:00:00Z"), Instant.parse("2026-07-09T00:00:00Z"), "FANTASY", "荒原"));
    }

    @Override
    public boolean sessionExists(String sessionId) {
      return true;
    }

    @Override
    public void deleteSession(String sessionId) {
    }
  }
}

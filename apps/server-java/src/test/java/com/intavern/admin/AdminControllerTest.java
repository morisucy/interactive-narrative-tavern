package com.intavern.admin;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.intavern.admin.persistence.AdminMapper;
import com.intavern.admin.persistence.AdminAdventureRecord;
import com.intavern.admin.persistence.AdminAttemptDiagnosticsRow;
import com.intavern.admin.persistence.AdminAuditLogRow;
import com.intavern.admin.persistence.AdminRoleRow;
import com.intavern.admin.persistence.AdminPermissionRow;
import com.intavern.admin.persistence.AdminRoleTemplateRow;
import com.intavern.admin.persistence.AdminMenuRow;
import com.intavern.admin.persistence.AdminFeatureRow;
import com.intavern.admin.persistence.AdminSessionRow;
import com.intavern.admin.persistence.AdminTurnDiagnosticsRow;
import com.intavern.admin.persistence.AdminAccountRow;
import com.intavern.auth.model.AuthPayloads.CapabilitiesPayload;
import com.intavern.auth.model.AuthPayloads.ProfilePayload;
import com.intavern.auth.model.AuthPayloads.SessionPayload;
import com.intavern.auth.model.AuthPayloads.AccountPayload;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class AdminControllerTest {

  @Test
  void unknownRoleIsRejected() throws Exception {
    MockMvc mockMvc = mockMvc("user-admin", "ADMIN");

    mockMvc.perform(put("/api/v1/admin/accounts/user-tester/roles/ROOT")
        .contentType("application/json").content("{\"reason\":\"test\"}"))
      .andExpect(status().isNotFound())
      .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  void concurrentAccountStateChangeIsRejected() throws Exception {
    MockMvc mockMvc = mockMvc("user-admin", "ADMIN");

    mockMvc.perform(post("/api/v1/admin/accounts/concurrent-change/disable")
        .contentType("application/json").content("{\"reason\":\"concurrent state test\"}"))
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.code").value("CONFLICT"));
  }

  @Test
  void adminCanListAccountsAndObserveAdventures() throws Exception {
    MockMvc mockMvc = mockMvc("user-admin", "ADMIN");

    mockMvc.perform(get("/api/v1/admin/accounts?page=1&limit=20"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.items[0].accountId").value("user-tester"))
      .andExpect(jsonPath("$.data.total").value(1));

    mockMvc.perform(get("/api/v1/admin/adventures?page=1&limit=20"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.items[0].id").value("session-1"))
      .andExpect(jsonPath("$.data.items[0].accountId").value("user-tester"))
      .andExpect(jsonPath("$.data.items[0].turnCount").value(3));

    mockMvc.perform(get("/api/v1/admin/adventures/session-1"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.id").value("session-1"))
      .andExpect(jsonPath("$.data.characterId").value("character-1"));
  }

  private MockMvc mockMvc(String accountId, String role) {
    Clock clock = Clock.fixed(Instant.parse("2026-07-09T12:00:00Z"), ZoneOffset.UTC);
    AdminService adminService = new AdminService(new FakeAdminMapper(), clock);
    ApiResponseFactory responses = new ApiResponseFactory(
      clock
    );
    return MockMvcBuilders
      .standaloneSetup(new AdminController(adminService, responses))
      .setControllerAdvice(new GlobalExceptionHandler(responses))
      .addFilters(new TraceIdFilter(), currentAccountFilter(accountId, role))
      .build();
  }

  private Filter currentAccountFilter(String accountId, String role) {
    return (request, response, chain) -> {
      List<String> permissions = "ADMIN".equals(role)
        ? List.of("account.read", "account.manage", "access.role.assign", "adventure.read")
        : List.of("auth.me.read", "adventure.play");
      CurrentUserContext.set(new AuthenticatedPrincipal(
        accountId,
        new SessionPayload("session", Instant.parse("2026-07-10T00:00:00Z"), Instant.parse("2026-07-09T00:00:00Z")),
        new AccountPayload(accountId, accountId + "@example.com", accountId, "ACTIVE", new ProfilePayload(accountId, "zh-CN", "Asia/Shanghai")),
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
    public long countAccounts() {
      return 1;
    }

    @Override
    public List<AdminAccountRow> listAccounts(int limit, int offset) {
      return List.of(new AdminAccountRow("user-tester", "tester@example.com", "tester", "ACTIVE", "TESTER", Instant.parse("2026-07-01T00:00:00Z"), null));
    }

    @Override
    public AdminAccountRow findAccountById(String accountId) {
      return new AdminAccountRow(accountId, accountId + "@example.com", accountId, "ACTIVE", "USER", Instant.parse("2026-07-01T00:00:00Z"), null);
    }

    @Override
    public long countRoleAssignments(String roleCode) {
      return 2;
    }

    @Override
    public boolean roleExists(String roleCode) {
      return !"ROOT".equals(roleCode);
    }

    @Override
    public List<AdminRoleRow> listRoleAccess() {
      return List.of();
    }

    @Override
    public AdminRoleRow findRoleAccess(String roleCode) {
      return null;
    }

    @Override
    public List<AdminPermissionRow> listPermissionCatalog() {
      return List.of();
    }

    @Override
    public List<AdminRoleTemplateRow> listRoleTemplates() {
      return List.of();
    }

    @Override
    public List<AdminMenuRow> listMenus() {
      return List.of();
    }

    @Override
    public boolean roleTemplateExists(String templateCode) {
      return false;
    }

    @Override
    public int insertCustomRole(String id, String code, String name, String description, Instant createdAt) {
      return 0;
    }

    @Override
    public void copyTemplatePermissions(String roleId, String templateCode, Instant createdAt) {
    }

    @Override
    public void copyTemplateMenus(String roleId, String templateCode, Instant createdAt) {
    }

    @Override
    public int updateCustomRole(String roleCode, String name, String description, Instant updatedAt) {
      return 0;
    }

    @Override
    public void deleteRolePermissions(String roleCode) {
    }

    @Override
    public int insertRolePermission(String id, String roleCode, String permissionCode, Instant createdAt) {
      return 0;
    }

    @Override
    public void deleteRoleMenus(String roleCode) {
    }

    @Override
    public int insertRoleMenu(String id, String roleCode, String menuId, Instant createdAt) {
      return 0;
    }

    @Override
    public List<AdminFeatureRow> listAccountFeatures(String accountId) {
      return List.of();
    }

    @Override
    public boolean featureExists(String featureCode) {
      return false;
    }

    @Override
    public void upsertAccountFeature(
      String id, String accountId, String featureCode, boolean enabled, String actorAccountId, Instant assignedAt
    ) {
    }

    @Override
    public void insertAdminCommandAudit(
      String id, String actorAccountId, String action, String targetType, String targetId,
      String requestId, String reason, String outcome, Instant createdAt
    ) {
    }

    @Override
    public int assignRole(String accountId, String roleCode, String actorAccountId, Instant assignedAt) {
      return 1;
    }

    @Override
    public int revokeRole(String accountId, String roleCode) {
      return 1;
    }

    @Override
    public void insertRoleAssignmentAudit(
      String id,
      String actorAccountId,
      String action,
      String targetAccountId,
      String requestId,
      String roleCode,
      String outcome,
      String reason,
      Instant createdAt
    ) {
    }

    @Override
    public int transitionAccountStatus(String accountId, String expectedStatus, String status, Instant updatedAt) {
      return "concurrent-change".equals(accountId) ? 0 : 1;
    }

    @Override
    public int revokeActiveSessionsForAccount(String accountId, Instant revokedAt) {
      return 0;
    }

    @Override
    public List<AdminSessionRow> listAccountSessions(String accountId) {
      return List.of();
    }

    @Override
    public String findSessionOwner(String sessionId) {
      return null;
    }

    @Override
    public int revokeSession(String accountId, String sessionId, Instant revokedAt) {
      return 0;
    }

    @Override
    public void insertAccountSupportAudit(
      String id,
      String actorAccountId,
      String action,
      String targetAccountId,
      String requestId,
      String reason,
      String outcome,
      Instant createdAt
    ) {
    }

    @Override
    public long countAdventures() {
      return 1;
    }

    @Override
    public boolean adventureExists(String adventureId) {
      return true;
    }

    @Override
    public AdminAdventureRecord findAdventureById(String adventureId) {
      return listAdventures(1, 0).get(0);
    }

    @Override
    public List<AdminAttemptDiagnosticsRow> listAttemptDiagnostics(String adventureId) {
      return List.of();
    }

    @Override
    public List<AdminTurnDiagnosticsRow> listTurnDiagnostics(String adventureId) {
      return List.of();
    }

    @Override
    public long countAuditLogs(
      String actorAccountId, String action, String targetId, Instant from, Instant to
    ) {
      return 0;
    }

    @Override
    public List<AdminAuditLogRow> listAuditLogs(
      String actorAccountId, String action, String targetId, Instant from, Instant to, int limit, int offset
    ) {
      return List.of();
    }

    @Override
    public List<AdminAdventureRecord> listAdventures(int limit, int offset) {
      return List.of(new AdminAdventureRecord(
        "session-1", "user-tester", "ACTIVE", 3, 3,
        Instant.parse("2026-07-01T00:00:00Z"), Instant.parse("2026-07-09T00:00:00Z"),
        "world-r1", "official", "荒原", "character-1", "米拉", "游侠", "STANDARD_LOCAL"
      ));
    }
  }
}

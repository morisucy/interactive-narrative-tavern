package com.intavern.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Access and Feature administration through public HTTP contracts on PostgreSQL.
 * Custom Roles copy a template once, then accept independently managed fixed
 * Permissions and per-client Menu Grants. Feature assignment changes product
 * availability without changing Role-based Permissions or quota policy.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminAccessManagementIntegrationTest {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  private static final ObjectMapper JSON = new ObjectMapper();

  @LocalServerPort
  private int port;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("intavern.test-console.enabled", () -> "true");
    registry.add("intavern.fixtures.enabled", () -> "true");
  }

  @Test
  void createsRoleFromTemplateThenUpdatesPermissionsAndClientMenus() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    JsonNode catalog = data(get("/api/v1/admin/access/catalog", adminToken));
    String accountsMenuId = findMenuId(catalog, "ADMIN_CONSOLE", "accounts");
    String accountPermission = "account.read";

    HttpResponse<String> created = post(
      "/api/v1/admin/access/roles",
      adminToken,
      """
      {"code":"SUPPORT_CUSTOM","name":"定制支持","description":"Support copy",\
       "templateCode":"SUPPORT","reason":"create support role INTAVERN-16"}
      """
    );
    assertThat(created.statusCode()).as(created.body()).isEqualTo(200);
    assertThat(data(created).path("isSystem").asBoolean()).isFalse();
    assertThat(texts(data(created).path("permissionCodes"))).contains("account.read");

    HttpResponse<String> updated = put(
      "/api/v1/admin/access/roles/SUPPORT_CUSTOM",
      adminToken,
      """
      {"name":"支持专员","description":"bounded support",\
       "permissionCodes":["account.read"],"menuIds":["%s"],\
       "reason":"limit role INTAVERN-16"}
      """.formatted(accountsMenuId)
    );
    assertThat(updated.statusCode()).as(updated.body()).isEqualTo(200);
    assertThat(data(updated).path("name").asText()).isEqualTo("支持专员");
    assertThat(texts(data(updated).path("permissionCodes"))).containsExactly(accountPermission);
    assertThat(texts(data(updated).path("menuIds"))).containsExactly(accountsMenuId);

    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AuditLog\" WHERE \"action\" IN ('ACCESS_ROLE_CREATED','ACCESS_ROLE_UPDATED') "
        + "AND \"targetId\" = 'SUPPORT_CUSTOM'",
      Integer.class
    )).isEqualTo(2);
    java.util.Map<String, Object> roleAudit = jdbcTemplate.queryForMap(
      "SELECT \"operatorUserId\", \"requestId\", \"detailJson\"::text AS detail FROM \"AuditLog\" "
        + "WHERE \"action\" = 'ACCESS_ROLE_UPDATED' AND \"targetId\" = 'SUPPORT_CUSTOM'"
    );
    assertThat(roleAudit.get("operatorUserId")).isEqualTo(accountIdByEmail("admin@example.com"));
    assertThat(roleAudit.get("requestId")).asString().isNotBlank();
    assertThat(roleAudit.get("detail")).asString()
      .contains("limit role INTAVERN-16", "UPDATED", "permissions=1", "menus=1");
  }

  @Test
  void assignsFeatureWithoutGrantingPermissionOrChangingQuota() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    String targetId = accountIdByEmail("user@example.com");
    int permissionsBefore = effectivePermissionCount(targetId);
    String quotaBefore = currentQuotaRevision(targetId);

    HttpResponse<String> response = put(
      "/api/v1/admin/accounts/" + targetId + "/features/gameplay.custom-world",
      adminToken,
      "{\"enabled\":true,\"reason\":\"enable requested capability INTAVERN-16\"}"
    );
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    assertThat(data(response).path("code").asText()).isEqualTo("gameplay.custom-world");
    assertThat(data(response).path("enabled").asBoolean()).isTrue();
    assertThat(data(response).path("explicitAssignment").asBoolean()).isTrue();
    assertThat(effectivePermissionCount(targetId)).isEqualTo(permissionsBefore);
    assertThat(currentQuotaRevision(targetId)).isEqualTo(quotaBefore);
    assertThat(jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM \"AuditLog\" WHERE \"action\" = 'ACCOUNT_FEATURE_ASSIGNED' AND \"targetId\" = ?",
      Integer.class,
      targetId
    )).isEqualTo(1);
    java.util.Map<String, Object> featureAudit = jdbcTemplate.queryForMap(
      "SELECT \"operatorUserId\", \"requestId\", \"detailJson\"::text AS detail FROM \"AuditLog\" "
        + "WHERE \"action\" = 'ACCOUNT_FEATURE_ASSIGNED' AND \"targetId\" = ?",
      targetId
    );
    assertThat(featureAudit.get("operatorUserId")).isEqualTo(accountIdByEmail("admin@example.com"));
    assertThat(featureAudit.get("requestId")).asString().isNotBlank();
    assertThat(featureAudit.get("detail")).asString()
      .contains("enable requested capability INTAVERN-16", "gameplay.custom-world", "enabled=true");
  }

  @Test
  void rejectsUnknownAccessValuesAndProtectsSystemRoles() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");

    assertThat(put(
      "/api/v1/admin/access/roles/ADMIN",
      adminToken,
      "{\"name\":\"Changed\",\"description\":\"\",\"permissionCodes\":[],\"menuIds\":[],\"reason\":\"bad\"}"
    ).statusCode()).isEqualTo(403);

    assertThat(post(
      "/api/v1/admin/access/roles",
      adminToken,
      "{\"code\":\"INVALID_GRANTS\",\"name\":\"Invalid grants target\",\"reason\":\"validation test\"}"
    ).statusCode()).isEqualTo(200);

    assertThat(put(
      "/api/v1/admin/access/roles/INVALID_GRANTS",
      adminToken,
      "{\"name\":\"Changed\",\"description\":\"\",\"permissionCodes\":[\"root.all\"],\"menuIds\":[],\"reason\":\"bad permission\"}"
    ).statusCode()).isEqualTo(400);

    assertThat(put(
      "/api/v1/admin/access/roles/INVALID_GRANTS",
      adminToken,
      "{\"name\":\"Changed\",\"description\":\"\",\"permissionCodes\":[],\"menuIds\":[\"missing-menu\"],\"reason\":\"bad menu\"}"
    ).statusCode()).isEqualTo(400);
  }

  @Test
  void requiresAuthenticationAndServerPermissionsForAccessAndFeatureCommands() throws Exception {
    String userToken = login("user@example.com", "User123456!");
    String targetId = accountIdByEmail("user@example.com");
    String createRole = "{\"code\":\"FORBIDDEN_ROLE\",\"name\":\"Forbidden\",\"reason\":\"must fail\"}";

    assertThat(post("/api/v1/admin/access/roles", null, createRole).statusCode()).isEqualTo(401);
    assertThat(post("/api/v1/admin/access/roles", userToken, createRole).statusCode()).isEqualTo(403);
    assertThat(put(
      "/api/v1/admin/accounts/" + targetId + "/features/gameplay.custom-world",
      userToken,
      "{\"enabled\":true,\"reason\":\"must fail\"}"
    ).statusCode()).isEqualTo(403);
  }

  private String findMenuId(JsonNode catalog, String applicationCode, String menuCode) {
    for (JsonNode menu : catalog.path("menus")) {
      if (applicationCode.equals(menu.path("clientApplicationCode").asText())
        && menuCode.equals(menu.path("code").asText())) {
        return menu.path("id").asText();
      }
    }
    throw new AssertionError("Menu not found: " + applicationCode + "/" + menuCode);
  }

  private java.util.List<String> texts(JsonNode array) {
    java.util.List<String> values = new java.util.ArrayList<>();
    array.forEach(node -> values.add(node.asText()));
    return values;
  }

  private int effectivePermissionCount(String accountId) {
    return jdbcTemplate.queryForObject("""
      SELECT COUNT(DISTINCT permission."code")
      FROM "UserRoleAssignment" assignment
      JOIN "RolePermission" role_permission ON role_permission."roleId" = assignment."roleId"
      JOIN "Permission" permission ON permission."id" = role_permission."permissionId"
      WHERE assignment."userId" = ?
      """, Integer.class, accountId);
  }

  private String currentQuotaRevision(String accountId) {
    return jdbcTemplate.queryForObject(
      "SELECT \"quotaPlanRevisionId\" FROM \"QuotaPlanAssignment\" WHERE \"userId\" = ? ORDER BY \"effectiveFrom\" DESC LIMIT 1",
      String.class,
      accountId
    );
  }

  private String accountIdByEmail(String email) {
    return jdbcTemplate.queryForObject("SELECT \"id\" FROM \"User\" WHERE \"email\" = ?", String.class, email);
  }

  private String login(String email, String password) throws Exception {
    HttpResponse<String> response = post(
      "/api/v1/auth/login", null, "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"
    );
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return data(response).path("accessToken").asText();
  }

  private JsonNode data(HttpResponse<String> response) throws Exception {
    return JSON.readTree(response.body()).path("data");
  }

  private HttpResponse<String> get(String path, String token) throws Exception {
    return send("GET", path, token, null);
  }

  private HttpResponse<String> post(String path, String token, String body) throws Exception {
    return send("POST", path, token, body);
  }

  private HttpResponse<String> put(String path, String token, String body) throws Exception {
    return send("PUT", path, token, body);
  }

  private HttpResponse<String> send(String method, String path, String token, String body) throws Exception {
    HttpRequest.Builder request = HttpRequest.newBuilder(uri(path));
    if (token != null) request.header("Authorization", "Bearer " + token);
    if (body != null) request.header("Content-Type", "application/json");
    request.method(method, body == null
      ? HttpRequest.BodyPublishers.noBody()
      : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
    return HttpClient.newBuilder().cookieHandler(new CookieManager()).build().send(
      request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
    );
  }

  private URI uri(String path) {
    return URI.create("http://127.0.0.1:" + port + path);
  }
}

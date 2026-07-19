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
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Read-only Access catalog on PostgreSQL: an operator holding
 * access.role.assign can read every role with its granted permission codes and
 * the full permission catalog, so the Admin can display "who can do what"
 * without the menu being the security boundary. An account without the
 * Permission is denied.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminAccessCatalogIntegrationTest {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  private static final ObjectMapper JSON = new ObjectMapper();

  @LocalServerPort
  private int port;

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("intavern.test-console.enabled", () -> "true");
    registry.add("intavern.fixtures.enabled", () -> "true");
  }

  @Test
  void listsRolesWithPermissionsAndTheFullPermissionCatalog() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");

    JsonNode catalog = data(get("/api/v1/admin/access/catalog", adminToken));

    List<String> roleCodes = texts(catalog.at("/roles"), "/code");
    assertThat(roleCodes).contains("ADMIN", "TESTER", "USER");

    JsonNode adminRole = null;
    for (JsonNode role : catalog.at("/roles")) {
      if ("ADMIN".equals(role.at("/code").asText())) {
        adminRole = role;
      }
    }
    assertThat(adminRole).as("ADMIN role present").isNotNull();
    assertThat(adminRole.at("/assignmentCount").asLong()).isGreaterThanOrEqualTo(1);
    List<String> adminPermissions = texts(adminRole.at("/permissionCodes"), "");
    assertThat(adminPermissions).contains(
      "access.role.assign", "account.read", "account.support.manage", "adventure.read", "audit.read"
    );

    List<String> permissionCodes = texts(catalog.at("/permissions"), "/code");
    assertThat(permissionCodes).contains(
      "access.role.assign", "account.support.manage", "audit.read"
    );
    // Every permission a role grants must exist in the catalog projection.
    assertThat(permissionCodes).containsAll(adminPermissions);
  }

  @Test
  void deniesAccessCatalogWithoutRoleAssignPermission() throws Exception {
    String playerToken = login("user@example.com", "User123456!");

    assertThat(get("/api/v1/admin/access/catalog", playerToken).statusCode()).isEqualTo(403);
  }

  private List<String> texts(JsonNode array, String pointer) {
    List<String> values = new ArrayList<>();
    for (JsonNode node : array) {
      values.add(pointer.isEmpty() ? node.asText() : node.at(pointer).asText());
    }
    return values;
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
    HttpRequest.Builder request = HttpRequest.newBuilder(uri(path));
    if (token != null) request.header("Authorization", "Bearer " + token);
    return client().send(request.GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
  }

  private HttpResponse<String> post(String path, String token, String body) throws Exception {
    HttpRequest.Builder request = HttpRequest.newBuilder(uri(path));
    if (token != null) request.header("Authorization", "Bearer " + token);
    if (body == null) {
      request.POST(HttpRequest.BodyPublishers.noBody());
    } else {
      request.header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
    }
    return client().send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
  }

  private HttpClient client() {
    return HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
  }

  private URI uri(String path) {
    return URI.create("http://127.0.0.1:" + port + path);
  }
}

package com.intavern.contract;

import static org.assertj.core.api.Assertions.assertThat;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.intavern.security.PermissionCatalog;
import com.intavern.security.PublicEndpoint;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OpenApiContractTest {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

  @LocalServerPort
  private int port;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  private RequestMappingHandlerMapping handlerMapping;

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("intavern.test-console.enabled", () -> "true");
  }

  @Test
  void runningJavaApplicationMatchesCommittedOpenApiContract() throws Exception {
    HttpResponse<String> response = HttpClient.newHttpClient().send(
      HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/v3/api-docs")).GET().build(),
      HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
    );

    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode actualContract = OBJECT_MAPPER.readTree(response.body());
    assertThat(actualContract.at("/paths/~1api~1v1~1auth~1login/post").isMissingNode()).isFalse();
    assertThat(actualContract.at("/paths/~1api~1v1~1account~1me/get").isMissingNode()).isFalse();
    assertThat(actualContract.at("/paths/~1api~1v1~1admin~1accounts/get").isMissingNode()).isFalse();
    assertThat(actualContract.at(
      "/paths/~1api~1v1~1admin~1accounts~1{accountId}~1mail-deliveries/get"
    ).isMissingNode()).isFalse();
    assertThat(actualContract.at(
      "/paths/~1api~1v1~1admin~1accounts~1{accountId}~1mail-deliveries~1{deliveryId}~1reconciliation/post"
    ).isMissingNode()).isFalse();
    assertThat(actualContract.at(
      "/paths/~1api~1v1~1admin~1operations~1account-mail-jobs~1reconciliation-required/get"
    ).isMissingNode()).isFalse();
    assertThat(actualContract.at("/paths/~1api~1v1~1admin~1adventures/get").isMissingNode()).isFalse();
    assertThat(actualContract.at("/paths/~1api~1v1~1admin~1adventures~1{id}/delete").isMissingNode()).isTrue();
    assertThat(actualContract.at("/paths/~1api~1v1~1admin~1sessions").isMissingNode()).isTrue();
    assertThat(actualContract.at("/paths/~1api~1v1~1admin~1users~1{id}~1role").isMissingNode()).isTrue();
    assertThat(actualContract.at("/components/schemas/UserPayload").isMissingNode()).isTrue();
    assertThat(actualContract.at("/components/schemas/AdminUserRecord").isMissingNode()).isTrue();
    assertThat(actualContract.at("/paths/~1api~1health/get").isMissingNode()).isFalse();
    assertThat(actualContract.at(
      "/paths/~1api~1health/get/responses/200/content/*~1*/schema/$ref"
    ).asText()).isEqualTo("#/components/schemas/ApiResponseLiveness");
    assertThat(actualContract.at(
      "/paths/~1api~1ready/get/responses/200/content/*~1*/schema/$ref"
    ).asText()).isEqualTo("#/components/schemas/ApiResponseReadiness");
    assertThat(actualContract.at(
      "/paths/~1api~1ready/get/responses/503/content/*~1*/schema/$ref"
    ).asText()).isEqualTo("#/components/schemas/ApiResponseReadiness");
    assertThat(actualContract.at(
      "/components/schemas/MailHealthSnapshot/properties/observedAt/format"
    ).asText()).isEqualTo("date-time");
    assertThat(StreamSupport.stream(actualContract.at(
      "/components/schemas/MailHealthSnapshot/properties/status/enum"
    ).spliterator(), false).map(JsonNode::asText).toList())
      .containsExactly("UNKNOWN", "UP", "DEGRADED");

    String canonicalContract = canonicalJson(actualContract);
    Path serverProject = Path.of(System.getProperty("intavern.project.basedir"));
    Path generatedContract = serverProject.resolve("target/openapi/java-api.json");
    Path committedContract = serverProject.resolve("../../packages/api-client/openapi/java-api.json").normalize();
    Files.createDirectories(generatedContract.getParent());
    Files.writeString(generatedContract, canonicalContract, StandardCharsets.UTF_8);

    if (Boolean.getBoolean("intavern.openapi.update")) {
      Files.createDirectories(committedContract.getParent());
      Files.writeString(committedContract, canonicalContract, StandardCharsets.UTF_8);
    }

    assertThat(committedContract)
      .as("Run scripts/update-java-openapi.sh after an intentional contract change")
      .exists();
    assertThat(canonicalJson(OBJECT_MAPPER.readTree(committedContract.toFile())))
      .as("Committed Java OpenAPI contract has drifted")
      .isEqualTo(canonicalContract);
  }

  @Test
  void endpointPermissionAndMenuMetadataReferencesTheJavaCatalog() {
    var databasePermissions = new TreeSet<>(
      jdbcTemplate.queryForList("SELECT \"code\" FROM \"Permission\"", String.class)
    );
    assertThat(databasePermissions).containsExactlyElementsOf(PermissionCatalog.codes());

    var unknownMenuPermissions = jdbcTemplate.queryForList(
      """
      SELECT DISTINCT m."requiredPermissionCode"
      FROM "ClientMenu" m
      LEFT JOIN "Permission" p ON p."code" = m."requiredPermissionCode"
      WHERE m."requiredPermissionCode" IS NOT NULL AND p."id" IS NULL
      """,
      String.class
    );
    assertThat(unknownMenuPermissions).isEmpty();

    var applicationHandlers = handlerMapping.getHandlerMethods().values().stream()
      .filter(handler -> handler.getBeanType().getPackageName().startsWith("com.intavern"))
      .toList();

    assertThat(applicationHandlers)
      .extracting(HandlerMethod::getMethod)
      .allSatisfy(method -> {
        PublicEndpoint publicEndpoint = AnnotatedElementUtils.findMergedAnnotation(method, PublicEndpoint.class);
        SaCheckLogin authenticatedEndpoint = AnnotatedElementUtils.findMergedAnnotation(method, SaCheckLogin.class);
        SaCheckPermission protectedEndpoint = AnnotatedElementUtils.findMergedAnnotation(method, SaCheckPermission.class);
        assertThat(
          (publicEndpoint != null ? 1 : 0)
            + (authenticatedEndpoint != null ? 1 : 0)
            + (protectedEndpoint != null ? 1 : 0)
        )
          .as("%s must declare exactly one access policy", method.toGenericString())
          .isEqualTo(1);
        if (protectedEndpoint != null) {
          assertThat(protectedEndpoint.value()).isNotEmpty();
          assertThat(protectedEndpoint.value())
            .as("%s references known Permissions", method.toGenericString())
            .allMatch(PermissionCatalog.codes()::contains);
        }
      });

    var enforcedPermissions = new TreeSet<String>();
    applicationHandlers.forEach(handler -> {
      SaCheckPermission protectedEndpoint = AnnotatedElementUtils.findMergedAnnotation(
        handler.getMethod(),
        SaCheckPermission.class
      );
      if (protectedEndpoint != null) {
        enforcedPermissions.addAll(java.util.List.of(protectedEndpoint.value()));
      }
    });
    assertThat(PermissionCatalog.codes())
      .as("Every catalog Permission must be enforced by a Java endpoint in the current slice")
      .containsExactlyElementsOf(enforcedPermissions);
  }

  private static String canonicalJson(JsonNode node) throws Exception {
    return OBJECT_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(sort(node)) + "\n";
  }

  private static JsonNode sort(JsonNode node) {
    if (node.isObject()) {
      ObjectNode sorted = OBJECT_MAPPER.createObjectNode();
      new TreeSet<>(node.properties().stream().map(java.util.Map.Entry::getKey).toList())
        .forEach(key -> sorted.set(key, sort(node.get(key))));
      return sorted;
    }
    if (node.isArray()) {
      ArrayNode sorted = OBJECT_MAPPER.createArrayNode();
      node.forEach(item -> sorted.add(sort(item)));
      return sorted;
    }
    return node;
  }
}

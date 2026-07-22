package com.intavern.world;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.minio.MinioClient;
import io.minio.StatObjectArgs;
import java.io.ByteArrayOutputStream;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * PostgreSQL + MinIO integration coverage for the private custom-World upload
 * path: a valid source is stored under a private random key and turned into an
 * immutable owner-private Revision through the Java domain flow, invalid content
 * and other accounts are rejected, duplicate uploads are refused, and a MinIO
 * outage degrades only the custom-World capability rather than the whole API.
 */
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CustomWorldUploadIntegrationTest {

  private static final ObjectMapper JSON = new ObjectMapper();
  private static final String MINIO_USER = "minioadmin";
  private static final String MINIO_PASSWORD = "minioadmin123";
  private static final String MINIO_BUCKET = "intavern-custom-world-it";

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  @Container
  private static final GenericContainer<?> MINIO = new GenericContainer<>(
    DockerImageName.parse("minio/minio:RELEASE.2025-02-28T09-55-16Z")
  ).withEnv("MINIO_ROOT_USER", MINIO_USER)
    .withEnv("MINIO_ROOT_PASSWORD", MINIO_PASSWORD)
    .withCommand("server", "/data")
    .withExposedPorts(9000)
    .waitingFor(Wait.forHttp("/minio/health/live").forPort(9000).withStartupTimeout(Duration.ofSeconds(60)));

  @LocalServerPort
  private int port;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  private static String minioEndpoint() {
    return "http://" + MINIO.getHost() + ":" + MINIO.getMappedPort(9000);
  }

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("intavern.test-console.enabled", () -> "true");
    registry.add("intavern.fixtures.enabled", () -> "true");
    registry.add("intavern.minio.endpoint", CustomWorldUploadIntegrationTest::minioEndpoint);
    registry.add("intavern.minio.access-key", () -> MINIO_USER);
    registry.add("intavern.minio.secret-key", () -> MINIO_PASSWORD);
    registry.add("intavern.minio.bucket", () -> MINIO_BUCKET);
  }

  private static String validSourceText(String marker) {
    return ("A quiet border town waits beyond the ember road. " + marker + " ")
      .repeat(6)
      + "The lantern-keepers guard the last gate against the coming dark.";
  }

  @Test
  @Order(1)
  void uploadsPrivateSourceThroughJavaDomainFlowAndKeepsItOwnerPrivate() throws Exception {
    prepareConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    activate(adminToken, "fake-llm-success", "custom-world:user-tester");
    String creatorToken = login("tester@example.com", "Tester123456!");

    HttpResponse<String> response = upload(
      creatorToken, "upload-success-" + UUID.randomUUID(), "world.txt", "text/plain",
      validSourceText("emberfall").getBytes(StandardCharsets.UTF_8)
    );

    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    String revisionId = data(response).path("worldRevisionId").asText();
    assertThat(revisionId).isNotBlank();

    var asset = jdbcTemplate.queryForMap("""
      SELECT "objectKey", "bucket", "visibility", "ownerUserId"
      FROM "AssetObject" WHERE "ownerUserId" = 'user-tester' ORDER BY "createdAt" DESC LIMIT 1
      """);
    assertThat(asset.get("objectKey").toString())
      .startsWith("custom-worlds/user-tester/")
      .endsWith("/source");
    assertThat(asset).containsEntry("visibility", "PRIVATE").containsEntry("bucket", MINIO_BUCKET);

    // The object is really persisted in MinIO under the private random key.
    MinioClient probe = MinioClient.builder()
      .endpoint(minioEndpoint()).credentials(MINIO_USER, MINIO_PASSWORD).build();
    var stat = probe.statObject(StatObjectArgs.builder()
      .bucket(MINIO_BUCKET).object(asset.get("objectKey").toString()).build());
    assertThat(stat.size()).isGreaterThan(0);

    // Owner-private visibility: the creator can select it, another account cannot.
    assertThat(hasOption(creatorToken, revisionId)).isTrue();
    assertThat(hasOption(login("user@example.com", "User123456!"), revisionId)).isFalse();
    assertThat(createDraft(creatorToken, revisionId).statusCode()).isEqualTo(200);
  }

  @Test
  @Order(2)
  void rejectsUnsupportedContentTypeBeforeTouchingStorage() throws Exception {
    prepareConfiguration();
    String creatorToken = login("tester@example.com", "Tester123456!");

    HttpResponse<String> response = upload(
      creatorToken, "upload-mime-" + UUID.randomUUID(), "world.pdf", "application/pdf",
      validSourceText("pdf").getBytes(StandardCharsets.UTF_8)
    );

    assertThat(response.statusCode()).isEqualTo(400);
  }

  @Test
  @Order(3)
  void rejectsADuplicateSourceUpload() throws Exception {
    prepareConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    activate(adminToken, "fake-llm-success", "custom-world:user-tester");
    String creatorToken = login("tester@example.com", "Tester123456!");
    byte[] content = validSourceText("duplicate-" + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);

    HttpResponse<String> first = upload(
      creatorToken, "upload-dup-a-" + UUID.randomUUID(), "world.txt", "text/plain", content
    );
    HttpResponse<String> second = upload(
      creatorToken, "upload-dup-b-" + UUID.randomUUID(), "world.txt", "text/plain", content
    );

    assertThat(first.statusCode()).as(first.body()).isEqualTo(200);
    assertThat(second.statusCode()).isEqualTo(409);
  }

  @Test
  @Order(4)
  void deniesUploadForAnAccountWithoutTheCustomWorldPermission() throws Exception {
    prepareConfiguration();
    String playerToken = login("user@example.com", "User123456!");

    HttpResponse<String> response = upload(
      playerToken, "upload-denied-" + UUID.randomUUID(), "world.txt", "text/plain",
      validSourceText("denied").getBytes(StandardCharsets.UTF_8)
    );

    assertThat(response.statusCode()).isEqualTo(403);
  }

  @Test
  @Order(5)
  void minioOutageDegradesUploadCapabilityWithoutTakingDownTheApi() throws Exception {
    prepareConfiguration();
    String adminToken = login("admin@example.com", "Admin123456!");
    activate(adminToken, "fake-llm-success", "custom-world:user-tester");
    String creatorToken = login("tester@example.com", "Tester123456!");

    MINIO.stop();

    HttpResponse<String> response = upload(
      creatorToken, "upload-outage-" + UUID.randomUUID(), "world.txt", "text/plain",
      validSourceText("outage-" + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8)
    );
    assertThat(JSON.readTree(response.body()).path("code").asText()).isEqualTo("CAPABILITY_UNAVAILABLE");

    // A non-object-storage endpoint keeps working: the whole API is not unready.
    assertThat(get("/api/v1/adventures/options", creatorToken).statusCode()).isEqualTo(200);
  }

  // --- helpers ---------------------------------------------------------------

  private void prepareConfiguration() throws Exception {
    String adminToken = login("admin@example.com", "Admin123456!");
    publishRevision(adminToken, "WORLD_REVISION", "world-emberfall-r1");
    publishRevision(adminToken, "MODEL_PROFILE_REVISION", "model-profile-standard-local-r1");
    publishRevision(adminToken, "GENERATION_POLICY_RELEASE", "generation-policy-baseline-r1");
    publishRevision(adminToken, "QUOTA_PLAN_REVISION", "quota-free-r1");
    publishRevision(adminToken, "QUOTA_PLAN_REVISION", "quota-tester-full-r1");
  }

  private void activate(String adminToken, String code, String scope) throws Exception {
    assertThat(post(
      "/api/v1/admin/test-console/scenarios/" + code,
      adminToken,
      "{\"scope\":\"" + scope + "\",\"ttlSeconds\":120}"
    ).statusCode()).isEqualTo(200);
  }

  private boolean hasOption(String token, String revisionId) throws Exception {
    JsonNode options = data(get("/api/v1/adventures/options", token));
    for (JsonNode option : options) {
      if (revisionId.equals(option.path("worldRevisionId").asText())) return true;
    }
    return false;
  }

  private HttpResponse<String> createDraft(String token, String revisionId) throws Exception {
    return post(
      "/api/v1/adventures",
      token,
      """
        {"worldRevisionId":"%s","modelProfileCode":"STANDARD_LOCAL",
         "character":{"name":"Custom-Mira","className":"Wayfarer","bio":"Custom world integration test",
         "attributes":{"insight":3,"resolve":3,"vitality":3},"talentIds":[]}}
        """.formatted(revisionId)
    );
  }

  private void publishRevision(String adminToken, String kind, String id) throws Exception {
    JsonNode revisions = data(get("/api/v1/admin/reference-data/revisions", adminToken));
    JsonNode revision = null;
    for (JsonNode candidate : revisions) {
      if (id.equals(candidate.path("id").asText())) {
        revision = candidate;
        break;
      }
    }
    assertThat(revision).as("Missing configuration revision %s", id).isNotNull();
    String lifecycle = revision.path("lifecycle").asText();
    if ("QUOTA_PLAN_REVISION".equals(kind)) {
      publishQuotaRevision(adminToken, id, lifecycle);
      return;
    }
    if ("MODEL_PROFILE_REVISION".equals(kind) || "GENERATION_POLICY_RELEASE".equals(kind)) {
      publishGenerationRevision(adminToken, kind, id, lifecycle);
      return;
    }
    String pathKind = kind.toLowerCase().replace('_', '-');
    if ("DRAFT".equals(lifecycle)) {
      assertThat(post(
        "/api/v1/admin/reference-data/revisions/" + pathKind + "/" + id + "/validate", adminToken, null
      ).statusCode()).isEqualTo(200);
      lifecycle = "VALIDATED";
    }
    if (!"ACTIVE".equals(lifecycle)) {
      assertThat(post(
        "/api/v1/admin/reference-data/revisions/" + pathKind + "/" + id + "/activate", adminToken, null
      ).statusCode()).isEqualTo(200);
    }
  }

  private void publishGenerationRevision(String token, String kind, String id, String lifecycle) throws Exception {
    String resource = "MODEL_PROFILE_REVISION".equals(kind)
      ? "model-profile-revisions" : "generation-policy-releases";
    if ("DRAFT".equals(lifecycle)) {
      assertThat(post("/api/v1/admin/generation-governance/" + resource + "/" + id + "/validate", token,
        "{\"reason\":\"prepare custom world fixture\"}").statusCode()).isEqualTo(200);
      lifecycle = "VALIDATED";
    }
    if ("VALIDATED".equals(lifecycle) || "RETIRED".equals(lifecycle)) {
      String action = "RETIRED".equals(lifecycle) ? "reactivate" : "activate";
      assertThat(post("/api/v1/admin/generation-governance/" + resource + "/" + id + "/" + action, token,
        "{\"reason\":\"publish custom world fixture\"}").statusCode()).isEqualTo(200);
    }
  }

  private void publishQuotaRevision(String adminToken, String id, String lifecycle) throws Exception {
    if ("DRAFT".equals(lifecycle)) {
      assertThat(post("/api/v1/admin/quota-governance/revisions/" + id + "/validate", adminToken,
        "{\"reason\":\"prepare custom world fixture\"}").statusCode()).isEqualTo(200);
      lifecycle = "VALIDATED";
    }
    if ("VALIDATED".equals(lifecycle) || "RETIRED".equals(lifecycle)) {
      String action = "RETIRED".equals(lifecycle) ? "reactivate" : "activate";
      assertThat(post("/api/v1/admin/quota-governance/revisions/" + id + "/" + action, adminToken,
        "{\"reason\":\"publish custom world fixture\"}").statusCode()).isEqualTo(200);
    }
  }

  private String login(String email, String password) throws Exception {
    HttpResponse<String> response = post(
      "/api/v1/auth/login", null, "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"
    );
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return data(response).path("accessToken").asText();
  }

  private HttpResponse<String> upload(
    String token, String commandId, String filename, String contentType, byte[] content
  ) throws Exception {
    String boundary = "----intavern" + UUID.randomUUID().toString().replace("-", "");
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    writeAscii(body, "--" + boundary + "\r\n");
    writeAscii(body, "Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n");
    writeAscii(body, "Content-Type: " + contentType + "\r\n\r\n");
    body.write(content);
    writeAscii(body, "\r\n");
    writePart(body, boundary, "commandId", commandId);
    writePart(body, boundary, "modelProfileCode", "STANDARD_LOCAL");
    writeAscii(body, "--" + boundary + "--\r\n");

    HttpRequest request = HttpRequest.newBuilder(uri("/api/v1/worlds/private/upload"))
      .header("Authorization", "Bearer " + token)
      .header("Content-Type", "multipart/form-data; boundary=" + boundary)
      .timeout(Duration.ofSeconds(30))
      .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
      .build();
    return client().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
  }

  private void writePart(ByteArrayOutputStream body, String boundary, String name, String value) throws Exception {
    writeAscii(body, "--" + boundary + "\r\n");
    writeAscii(body, "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n");
    writeAscii(body, value + "\r\n");
  }

  private void writeAscii(ByteArrayOutputStream body, String text) throws Exception {
    body.write(text.getBytes(StandardCharsets.UTF_8));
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

package com.intavern.db;

import static org.assertj.core.api.Assertions.assertThat;

import com.intavern.security.PermissionCatalog;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.testcontainers.containers.PostgreSQLContainer;

class FlywaySchemaTest {

  private static final List<String> REQUIRED_TABLES = List.of(
    "User",
    "AuthSession",
    "Permission",
    "RoleDefinition",
    "QuotaPlan",
    "WorldTemplate",
    "GameSession",
    "GameTurn",
    "LlmRequestLog",
    "AssetObject",
    "AuditLog",
    "PipelineRun",
    "ReleaseVersion",
    "DeploymentRecord"
  );

  @Test
  void initMigrationContainsRequiredTables() throws Exception {
    ClassPathResource migration = new ClassPathResource("db/migration/V1__init_schema.sql");

    assertThat(migration.exists()).isTrue();

    String sql = migration.getContentAsString(StandardCharsets.UTF_8);
    for (String tableName : REQUIRED_TABLES) {
      assertThat(sql).contains("CREATE TABLE \"" + tableName + "\"");
    }
  }

  @Test
  void commercialSeedMigrationContainsCoreFoundationData() throws Exception {
    ClassPathResource migration = new ClassPathResource("db/migration/V2__commercial_seed.sql");

    assertThat(migration.exists()).isTrue();

    String sql = migration.getContentAsString(StandardCharsets.UTF_8);
    assertThat(sql)
      .contains("INSERT INTO \"Permission\"")
      .contains("INSERT INTO \"RoleDefinition\"")
      .contains("INSERT INTO \"QuotaPlan\"")
      .contains("INSERT INTO \"User\"")
      .contains("INSERT INTO \"AdminMenu\"")
      .contains("INSERT INTO \"DeploymentTarget\"")
      .contains("role-admin")
      .contains("role-tester")
      .contains("role-user")
      .contains("quota-admin-full")
      .contains("quota-tester-full")
      .contains("quota-free")
      .contains("user-admin")
      .contains("user-tester")
      .contains("user-normal")
      .contains("pipeline-local-bootstrap")
      .contains("deployment-local-bootstrap");
  }

  @Test
  void localStackUsesJavaFlywayInsteadOfPrismaRuntimeMigration() throws Exception {
    Path repositoryRoot = Path.of("..", "..").toAbsolutePath().normalize();
    String stackDeploy = Files.readString(repositoryRoot.resolve("scripts/stack-deploy.sh"), StandardCharsets.UTF_8);
    String renderStackConfig = Files.readString(repositoryRoot.resolve("scripts/render-stack-config.sh"), StandardCharsets.UTF_8);
    String packageJson = Files.readString(repositoryRoot.resolve("package.json"), StandardCharsets.UTF_8);
    String exampleConfig = Files.readString(repositoryRoot.resolve("config/local-stack.env.example"), StandardCharsets.UTF_8);

    assertThat(stackDeploy)
      .contains("API_RUNTIME=\"${API_RUNTIME:-java}\"")
      .doesNotContain("prisma:generate")
      .doesNotContain("prisma:push")
      .doesNotContain("seed:commercial")
      .doesNotContain("seed:ops-console");

    assertThat(renderStackConfig).contains("API_RUNTIME=\"${API_RUNTIME:-java}\"");
    assertThat(renderStackConfig).doesNotContain("ENABLE_SEED_OPS_CONSOLE");
    assertThat(exampleConfig).contains("API_RUNTIME=java");
    assertThat(exampleConfig).doesNotContain("ENABLE_SEED_OPS_CONSOLE");
    assertThat(packageJson)
      .doesNotContain("\"prisma:generate\"")
      .doesNotContain("\"prisma:push\"")
      .doesNotContain("\"seed:commercial\"");
  }

  @Test
  void flywayCreatesRequiredTablesInPostgres() throws Exception {
    try (PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
      postgres.start();

      Flyway.configure()
        .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();

      try (Connection connection = DriverManager.getConnection(
        postgres.getJdbcUrl(),
        postgres.getUsername(),
        postgres.getPassword()
      )) {
        for (String tableName : REQUIRED_TABLES) {
          try (ResultSet tables = connection.getMetaData().getTables(null, "public", tableName, new String[] { "TABLE" })) {
            assertThat(tables.next()).as("table %s exists", tableName).isTrue();
          }
        }
        assertThat(queryString(connection, "SELECT \"email\" FROM \"User\" WHERE \"id\" = 'user-admin'"))
          .isEqualTo("admin@example.com");
        assertThat(queryString(connection, """
          SELECT udt_name
          FROM information_schema.columns
          WHERE table_schema = 'public' AND table_name = 'User' AND column_name = 'role'
          """))
          .isEqualTo("UserRole");
        assertThat(queryString(connection, """
          SELECT data_type
          FROM information_schema.columns
          WHERE table_schema = 'public' AND table_name = 'GameSession' AND column_name = 'currentAttributesJson'
          """))
          .isEqualTo("jsonb");
        assertThat(queryStrings(connection, "SELECT \"code\" FROM \"RoleDefinition\" ORDER BY \"code\""))
          .containsExactly("ADMIN", "TESTER", "USER");
        assertThat(queryStrings(connection, "SELECT \"code\" FROM \"QuotaPlan\" ORDER BY \"code\""))
          .containsExactly("ADMIN_FULL", "FREE", "TESTER_FULL");
        assertThat(queryStrings(connection, "SELECT \"code\" FROM \"Permission\" ORDER BY \"code\""))
          .containsExactlyElementsOf(PermissionCatalog.codes());
        assertThat(queryStrings(connection, "SELECT \"code\" FROM \"FeatureFlag\" ORDER BY \"code\""))
          .containsExactly(
            "admin.portal",
            "gameplay.core",
            "gameplay.custom-world",
            "gameplay.history-export",
            "gameplay.premium-models",
            "ops.console"
          );
        assertThat(queryStrings(connection, """
          SELECT "code" || ':' || "requiredPermissionCode"
          FROM "AdminMenu"
          ORDER BY "code"
          """))
          .containsExactly(
            "dashboard:ops.console.read",
            "ops:ops.console.read",
            "ops-console:ops.console.read",
            "releases:release.read",
            "sessions:game.session.read",
            "users:user.read"
          );
        assertThat(queryStrings(connection, """
          SELECT r."code" || ':' || COUNT(*)::text
          FROM "RolePermission" rp
          JOIN "RoleDefinition" r ON r."id" = rp."roleId"
          GROUP BY r."code"
          ORDER BY r."code"
          """))
          .containsExactly("ADMIN:12", "TESTER:6", "USER:4");
      }
    }
  }

  private static String queryString(Connection connection, String sql) throws Exception {
    try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
      assertThat(result.next()).as("query returned a row: %s", sql).isTrue();
      return result.getString(1);
    }
  }

  private static List<String> queryStrings(Connection connection, String sql) throws Exception {
    try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
      List<String> values = new ArrayList<>();
      while (result.next()) {
        values.add(result.getString(1));
      }
      return values;
    }
  }
}

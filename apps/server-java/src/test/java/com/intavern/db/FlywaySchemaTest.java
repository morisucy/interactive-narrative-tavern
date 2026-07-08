package com.intavern.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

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
  void flywayCreatesRequiredTablesInPostgresWhenConfigured() throws Exception {
    String databaseUrl = System.getenv("FLYWAY_SCHEMA_TEST_DATABASE_URL");
    Assumptions.assumeTrue(databaseUrl != null && !databaseUrl.isBlank());

    String user = System.getenv().getOrDefault("FLYWAY_SCHEMA_TEST_DATABASE_USER", "intavern");
    String password = System.getenv().getOrDefault("FLYWAY_SCHEMA_TEST_DATABASE_PASSWORD", "intavern_local_dev");

    Flyway.configure()
      .dataSource(databaseUrl, user, password)
      .cleanDisabled(false)
      .locations("classpath:db/migration")
      .load()
      .clean();

    Flyway.configure()
      .dataSource(databaseUrl, user, password)
      .locations("classpath:db/migration")
      .load()
      .migrate();

    try (Connection connection = DriverManager.getConnection(databaseUrl, user, password)) {
      for (String tableName : REQUIRED_TABLES) {
        try (ResultSet tables = connection.getMetaData().getTables(null, "public", tableName, new String[] { "TABLE" })) {
          assertThat(tables.next()).as("table %s exists", tableName).isTrue();
        }
      }
    }
  }
}

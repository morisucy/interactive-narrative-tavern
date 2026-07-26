package com.intavern.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
    "AccountMailDelivery",
    "AccountMailDeliveryJob",
    "AccountMailDeliveryPayload",
    "AccountMailDeliveryReconciliation",
    "AccountPasswordResetToken",
    "Permission",
    "RoleDefinition",
    "RoleTemplate",
    "ClientApplication",
    "ClientMenu",
    "RoleMenuGrant",
    "QuotaPlan",
    "QuotaPlanRevision",
    "World",
    "WorldRevision",
    "WorldRevisionSafetyAssessment",
    "WorldPublicationReview",
    "WorldSafetyBlockEvent",
    "AdventureLegacy",
    "ModelProfile",
    "ModelProfileRevision",
    "GenerationPolicy",
    "GenerationPolicyRelease",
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
  void migrationsContainRequiredTables() throws Exception {
    String sql = String.join("\n",
      migrationSql("db/migration/V1__init_schema.sql"),
      migrationSql("db/migration/V5__account_email_verification.sql"),
      migrationSql("db/migration/V6__client_menus_and_role_templates.sql"),
      migrationSql("db/migration/V8__versioned_reference_data_and_test_console.sql"),
      migrationSql("db/migration/V16__private_custom_world_revisions.sql"),
      migrationSql("db/migration/V17__custom_world_generation_attempts.sql"),
      migrationSql("db/migration/V19__world_publication_review_and_safety_blocks.sql"),
      migrationSql("db/migration/V20__adventure_legacy.sql"),
      migrationSql("db/migration/V21__m1_fast_local_model_profile.sql"),
      migrationSql("db/migration/V33__account_verification_mail_delivery.sql"),
      migrationSql("db/migration/V34__account_password_reset.sql"),
      migrationSql("db/migration/V35__classify_account_mail_delivery_failures.sql"),
      migrationSql("db/migration/V36__account_mail_delivery_jobs.sql"),
      migrationSql("db/migration/V38__account_mail_delivery_reconciliation.sql")
    );
    for (String tableName : REQUIRED_TABLES) {
      assertThat(sql).contains("CREATE TABLE \"" + tableName + "\"");
    }
  }

  @Test
  void v35BackfillsFailureClassAndEnforcesTerminalDecisionShape() throws Exception {
    try (PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
      postgres.start();

      Flyway.configure()
        .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .locations("classpath:db/migration")
        .target("34")
        .load()
        .migrate();

      try (Connection connection = DriverManager.getConnection(
        postgres.getJdbcUrl(),
        postgres.getUsername(),
        postgres.getPassword()
      ); Statement statement = connection.createStatement()) {
        statement.executeUpdate("""
          INSERT INTO "User" ("id", "nickname", "updatedAt")
          VALUES ('v35-mail-user', 'V35 mail fixture', CURRENT_TIMESTAMP)
          """);
        statement.executeUpdate("""
          INSERT INTO "AccountVerificationToken" (
            "id", "userId", "tokenHash", "expiresAt", "createdAt"
          ) VALUES (
            'v35-mail-token', 'v35-mail-user', 'v35-mail-token-hash',
            CURRENT_TIMESTAMP + INTERVAL '1 hour', CURRENT_TIMESTAMP
          )
          """);
        statement.executeUpdate("""
          INSERT INTO "AccountMailDelivery" (
            "id", "userId", "verificationTokenId", "tokenReferenceId", "kind", "status",
            "attemptCount", "lastAttemptAt", "lastErrorCode", "expiresAt", "createdAt", "updatedAt"
          ) VALUES (
            'v35-mail-delivery', 'v35-mail-user', 'v35-mail-token', 'v35-mail-token',
            'EMAIL_VERIFICATION', 'RETRYABLE_FAILED', 1, CURRENT_TIMESTAMP, NULL,
            CURRENT_TIMESTAMP + INTERVAL '1 hour', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
          )
          """);
      }

      Flyway.configure()
        .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .locations("classpath:db/migration")
        .target("35")
        .load()
        .migrate();

      try (Connection connection = DriverManager.getConnection(
        postgres.getJdbcUrl(),
        postgres.getUsername(),
        postgres.getPassword()
      ); Statement statement = connection.createStatement()) {
        assertThat(queryString(connection, """
          SELECT "status" || ':' || "failureClass" || ':' || "lastErrorCode"
          FROM "AccountMailDelivery"
          WHERE "id" = 'v35-mail-delivery'
          """))
          .isEqualTo("RETRYABLE_FAILED:TRANSIENT:DELIVERY_UNAVAILABLE");
        assertThat(queryString(connection, """
          SELECT pg_get_constraintdef(oid)
          FROM pg_constraint
          WHERE conrelid = '"AccountMailDelivery"'::regclass
            AND conname = 'AccountMailDelivery_status_check'
          """))
          .contains("PERMANENT_FAILED")
          .contains("DELIVERY_INDETERMINATE");
        assertThatThrownBy(() -> statement.executeUpdate("""
          UPDATE "AccountMailDelivery"
          SET "status" = 'PERMANENT_FAILED',
              "failureClass" = 'TRANSIENT',
              "lastErrorCode" = 'SMTP_PERMANENT_FAILURE'
          WHERE "id" = 'v35-mail-delivery'
          """))
          .hasMessageContaining("AccountMailDelivery_failure_state_check");
        assertThatThrownBy(() -> statement.executeUpdate("""
          UPDATE "AccountMailDelivery"
          SET "lastErrorCode" = 'smtp provider message'
          WHERE "id" = 'v35-mail-delivery'
          """))
          .hasMessageContaining("AccountMailDelivery_failure_state_check");
        assertThatThrownBy(() -> statement.executeUpdate("""
          UPDATE "AccountMailDelivery"
          SET "lastErrorCode" = NULL
          WHERE "id" = 'v35-mail-delivery'
          """))
          .hasMessageContaining("AccountMailDelivery_failure_state_check");
      }
    }
  }

  @Test
  void v36QuarantinesLegacyPendingMailAndEnforcesRecoverableJobShape() throws Exception {
    try (PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
      postgres.start();

      Flyway.configure()
        .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .locations("classpath:db/migration")
        .target("35")
        .load()
        .migrate();

      try (Connection connection = DriverManager.getConnection(
        postgres.getJdbcUrl(),
        postgres.getUsername(),
        postgres.getPassword()
      ); Statement statement = connection.createStatement()) {
        statement.executeUpdate("""
          INSERT INTO "User" ("id", "nickname", "updatedAt")
          VALUES ('v36-mail-user', 'V36 mail fixture', CURRENT_TIMESTAMP)
          """);
        statement.executeUpdate("""
          INSERT INTO "AccountVerificationToken" (
            "id", "userId", "tokenHash", "expiresAt", "usedAt", "invalidatedAt", "createdAt"
          ) VALUES
            ('v36-token-pending', 'v36-mail-user', 'v36-token-hash-pending',
             CURRENT_TIMESTAMP + INTERVAL '1 hour', NULL, NULL, CURRENT_TIMESTAMP),
            ('v36-token-sent', 'v36-mail-user', 'v36-token-hash-sent',
             CURRENT_TIMESTAMP + INTERVAL '1 hour', CURRENT_TIMESTAMP, NULL, CURRENT_TIMESTAMP),
            ('v36-token-failed', 'v36-mail-user', 'v36-token-hash-failed',
             CURRENT_TIMESTAMP + INTERVAL '1 hour', NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
          """);
        statement.executeUpdate("""
          INSERT INTO "AccountMailDelivery" (
            "id", "userId", "verificationTokenId", "tokenReferenceId", "kind", "status",
            "attemptCount", "lastAttemptAt", "lastErrorCode", "failureClass",
            "expiresAt", "createdAt", "updatedAt"
          ) VALUES
            ('v36-delivery-pending', 'v36-mail-user', 'v36-token-pending', 'v36-token-pending',
             'EMAIL_VERIFICATION', 'PENDING', 0, NULL, NULL, NULL,
             CURRENT_TIMESTAMP + INTERVAL '1 hour', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
            ('v36-delivery-sent', 'v36-mail-user', 'v36-token-sent', 'v36-token-sent',
             'EMAIL_VERIFICATION', 'SENT', 1, CURRENT_TIMESTAMP, NULL, NULL,
             CURRENT_TIMESTAMP + INTERVAL '1 hour', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
            ('v36-delivery-failed', 'v36-mail-user', 'v36-token-failed', 'v36-token-failed',
             'EMAIL_VERIFICATION', 'RETRYABLE_FAILED', 1, CURRENT_TIMESTAMP,
             'SMTP_CONNECTIVITY_FAILURE', 'TRANSIENT',
             CURRENT_TIMESTAMP + INTERVAL '1 hour', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
          """);
      }

      Flyway.configure()
        .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .locations("classpath:db/migration")
        .target("36")
        .load()
        .migrate();

      try (Connection connection = DriverManager.getConnection(
        postgres.getJdbcUrl(),
        postgres.getUsername(),
        postgres.getPassword()
      ); Statement statement = connection.createStatement()) {
        assertThat(queryString(connection, """
          SELECT "status" || ':' || "failureClass" || ':' || "lastErrorCode" || ':' || "terminalReasonCode"
          FROM "AccountMailDelivery"
          WHERE "id" = 'v36-delivery-pending'
          """))
          .isEqualTo(
            "DELIVERY_INDETERMINATE:INDETERMINATE:" +
              "LEGACY_RECOVERY_STATE_UNKNOWN:LEGACY_RECOVERY_STATE_UNKNOWN"
          );
        assertThat(queryStrings(connection, """
          SELECT "deliveryId" || ':' || "status"
          FROM "AccountMailDeliveryJob"
          ORDER BY "deliveryId"
          """))
          .containsExactly(
            "v36-delivery-failed:DEAD_LETTER",
            "v36-delivery-pending:RECONCILIATION_REQUIRED",
            "v36-delivery-sent:COMPLETED"
          );
        assertThat(queryString(connection, """
          SELECT COUNT(*)::text
          FROM "AccountMailDelivery" delivery
          LEFT JOIN "AccountMailDeliveryJob" job ON job."deliveryId" = delivery."id"
          WHERE job."deliveryId" IS NULL
          """))
          .as("every pre-V36 delivery has one terminal job")
          .isEqualTo("0");
        assertThat(queryString(connection, "SELECT COUNT(*)::text FROM \"AccountMailDeliveryPayload\""))
          .as("legacy rows cannot manufacture a recoverable plaintext payload")
          .isEqualTo("0");
        assertThat(queryString(connection, """
          SELECT pg_get_constraintdef(oid)
          FROM pg_constraint
          WHERE conrelid = '"AccountMailDelivery"'::regclass
            AND conname = 'AccountMailDelivery_status_check'
          """))
          .contains("SUPERSEDED")
          .contains("EXPIRED");

        statement.executeUpdate("""
          UPDATE "AccountVerificationToken"
          SET "invalidatedAt" = CURRENT_TIMESTAMP
          WHERE "id" = 'v36-token-pending'
          """);
        statement.executeUpdate("""
          INSERT INTO "AccountVerificationToken" (
            "id", "userId", "tokenHash", "expiresAt", "createdAt"
          ) VALUES (
            'v36-token-successor', 'v36-mail-user', 'v36-token-hash-successor',
            CURRENT_TIMESTAMP + INTERVAL '1 hour', CURRENT_TIMESTAMP
          )
          """);
        statement.executeUpdate("""
          INSERT INTO "AccountMailDelivery" (
            "id", "userId", "verificationTokenId", "tokenReferenceId", "kind", "status",
            "attemptCount", "expiresAt", "replacesDeliveryId", "createdAt", "updatedAt"
          ) VALUES (
            'v36-delivery-successor', 'v36-mail-user', 'v36-token-successor', 'v36-token-successor',
            'EMAIL_VERIFICATION', 'PENDING', 0, CURRENT_TIMESTAMP + INTERVAL '1 hour',
            'v36-delivery-failed', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
          )
          """);
        statement.executeUpdate("""
          INSERT INTO "AccountMailDeliveryJob" (
            "deliveryId", "status", "nextAttemptAt", "createdAt", "updatedAt"
          ) VALUES (
            'v36-delivery-successor', 'READY', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
          )
          """);
        statement.executeUpdate("""
          INSERT INTO "AccountMailDeliveryPayload" (
            "deliveryId", "formatVersion", "keyId", "nonce", "ciphertext", "recoverableUntil", "createdAt"
          ) VALUES (
            'v36-delivery-successor', 1, 'local-mail-key',
            decode('00112233445566778899aabb', 'hex'),
            decode('00112233445566778899aabbccddeeff', 'hex'),
            CURRENT_TIMESTAMP + INTERVAL '30 minutes', CURRENT_TIMESTAMP
          )
          """);

        assertThatThrownBy(() -> statement.executeUpdate("""
          UPDATE "AccountMailDeliveryJob"
          SET "status" = 'RUNNING', "nextAttemptAt" = NULL
          WHERE "deliveryId" = 'v36-delivery-successor'
          """))
          .hasMessageContaining("AccountMailDeliveryJob_state_shape_check");
        assertThatThrownBy(() -> statement.executeUpdate("""
          UPDATE "AccountMailDeliveryJob"
          SET "lastFailureClass" = 'PERMANENT', "lastErrorCode" = 'SMTP_PERMANENT_REJECTION'
          WHERE "deliveryId" = 'v36-delivery-successor'
          """))
          .hasMessageContaining("AccountMailDeliveryJob_failure_state_check");
        assertThatThrownBy(() -> statement.executeUpdate("""
          UPDATE "AccountMailDeliveryPayload"
          SET "nonce" = decode('', 'hex')
          WHERE "deliveryId" = 'v36-delivery-successor'
          """))
          .hasMessageContaining("AccountMailDeliveryPayload_cipher_shape_check");
        assertThatThrownBy(() -> statement.executeUpdate("""
          UPDATE "AccountMailDelivery"
          SET "status" = 'SUPERSEDED'
          WHERE "id" = 'v36-delivery-successor'
          """))
          .hasMessageContaining("AccountMailDelivery_failure_state_check");
        assertThatThrownBy(() -> statement.executeUpdate("""
          UPDATE "AccountMailDelivery"
          SET "replacesDeliveryId" = "id"
          WHERE "id" = 'v36-delivery-successor'
          """))
          .hasMessageContaining("AccountMailDelivery_replacement_shape_check");
        assertThatThrownBy(() -> statement.executeUpdate("""
          UPDATE "AccountMailDelivery"
          SET "replacesDeliveryId" = 'v36-delivery-failed'
          WHERE "id" = 'v36-delivery-sent'
          """))
          .hasMessageContaining("AccountMailDelivery_replacesDeliveryId_key");
      }
    }
  }

  @Test
  void v37AddsMailJobDiagnosticsAccessMetadataForAdministratorsOnly() throws Exception {
    try (PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
      postgres.start();

      Flyway.configure()
        .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .locations("classpath:db/migration")
        .target("37")
        .load()
        .migrate();

      try (Connection connection = DriverManager.getConnection(
        postgres.getJdbcUrl(),
        postgres.getUsername(),
        postgres.getPassword()
      )) {
        assertThat(queryString(connection, """
          SELECT "code" || ':' || "module"
          FROM "Permission"
          WHERE "code" = 'job.diagnostics.read'
          """))
          .isEqualTo("job.diagnostics.read:OPS");
        assertThat(queryStrings(connection, """
          SELECT role."code"
          FROM "RolePermission" grant_row
          JOIN "RoleDefinition" role ON role."id" = grant_row."roleId"
          JOIN "Permission" permission ON permission."id" = grant_row."permissionId"
          WHERE permission."code" = 'job.diagnostics.read'
          ORDER BY role."code"
          """))
          .containsExactly("ADMIN");
        assertThat(queryStrings(connection, """
          SELECT template."code"
          FROM "RoleTemplatePermission" grant_row
          JOIN "RoleTemplate" template ON template."id" = grant_row."roleTemplateId"
          JOIN "Permission" permission ON permission."id" = grant_row."permissionId"
          WHERE permission."code" = 'job.diagnostics.read'
          ORDER BY template."code"
          """))
          .containsExactly("ADMINISTRATOR");
        assertThat(queryStrings(connection, """
          SELECT application."code" || ':' || menu."code" || ':' || menu."path" || ':' ||
            menu."requiredPermissionCode"
          FROM "ClientMenu" menu
          JOIN "ClientApplication" application ON application."id" = menu."clientApplicationId"
          WHERE menu."code" = 'operations'
          ORDER BY application."code"
          """))
          .containsExactly("ADMIN_CONSOLE:operations:/operations:job.diagnostics.read");
        assertThat(queryStrings(connection, """
          SELECT role."code"
          FROM "RoleMenuGrant" grant_row
          JOIN "RoleDefinition" role ON role."id" = grant_row."roleId"
          JOIN "ClientMenu" menu ON menu."id" = grant_row."menuId"
          WHERE menu."code" = 'operations'
          ORDER BY role."code"
          """))
          .containsExactly("ADMIN");
        assertThat(queryStrings(connection, """
          SELECT template."code"
          FROM "RoleTemplateMenuGrant" grant_row
          JOIN "RoleTemplate" template ON template."id" = grant_row."roleTemplateId"
          JOIN "ClientMenu" menu ON menu."id" = grant_row."menuId"
          WHERE menu."code" = 'operations'
          ORDER BY template."code"
          """))
          .containsExactly("ADMINISTRATOR");
      }
    }
  }

  @Test
  void v38AddsConstrainedMailReconciliationAndGrantsItsPermissionToSupportRoles() throws Exception {
    try (PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
      postgres.start();

      Flyway.configure()
        .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .locations("classpath:db/migration")
        .target("38")
        .load()
        .migrate();

      try (Connection connection = DriverManager.getConnection(
        postgres.getJdbcUrl(),
        postgres.getUsername(),
        postgres.getPassword()
      )) {
        assertThat(queryStrings(connection, """
          SELECT conname
          FROM pg_constraint
          WHERE conrelid = '"AccountMailDeliveryReconciliation"'::regclass
          ORDER BY conname
          """))
          .containsExactly(
            "AccountMailDeliveryReconciliation_accountId_fkey",
            "AccountMailDeliveryReconciliation_action_check",
            "AccountMailDeliveryReconciliation_decision_check",
            "AccountMailDeliveryReconciliation_deliveryId_fkey",
            "AccountMailDeliveryReconciliation_evidence_source_check",
            "AccountMailDeliveryReconciliation_operatorUserId_fkey",
            "AccountMailDeliveryReconciliation_pkey",
            "AccountMailDeliveryReconciliation_prior_state_check",
            "AccountMailDeliveryReconciliation_purpose_check",
            "AccountMailDeliveryReconciliation_successorDeliveryId_fkey",
            "AccountMailDeliveryReconciliation_text_check"
          );
        assertThat(queryString(connection, """
          SELECT pg_get_constraintdef(oid)
          FROM pg_constraint
          WHERE conrelid = '"AccountMailDeliveryReconciliation"'::regclass
            AND conname = 'AccountMailDeliveryReconciliation_pkey'
          """))
          .isEqualTo("PRIMARY KEY (\"deliveryId\")");
        assertThat(queryStrings(connection, """
          SELECT
            constraint_row.conname || ':' ||
            source_column.attname || ':' ||
            constraint_row.confrelid::regclass::text || ':' ||
            constraint_row.confupdtype::text || ':' ||
            constraint_row.confdeltype::text
          FROM pg_constraint constraint_row
          JOIN LATERAL unnest(constraint_row.conkey)
            WITH ORDINALITY AS source_key(attnum, position) ON true
          JOIN pg_attribute source_column
            ON source_column.attrelid = constraint_row.conrelid
            AND source_column.attnum = source_key.attnum
          WHERE constraint_row.conrelid = '"AccountMailDeliveryReconciliation"'::regclass
            AND constraint_row.contype = 'f'
          ORDER BY constraint_row.conname, source_key.position
          """))
          .containsExactly(
            "AccountMailDeliveryReconciliation_accountId_fkey:accountId:\"User\":c:c",
            "AccountMailDeliveryReconciliation_deliveryId_fkey:deliveryId:\"AccountMailDelivery\":c:c",
            "AccountMailDeliveryReconciliation_operatorUserId_fkey:operatorUserId:\"User\":c:n",
            "AccountMailDeliveryReconciliation_successorDeliveryId_fkey:" +
              "successorDeliveryId:\"AccountMailDelivery\":c:r"
          );

        assertThat(queryString(connection, """
          SELECT data_type || ':' || datetime_precision
          FROM information_schema.columns
          WHERE table_schema = 'public'
            AND table_name = 'AccountMailDeliveryReconciliation'
            AND column_name = 'resolvedAt'
          """))
          .as("resolution time is timezone-aware from the first published shape")
          .isEqualTo("timestamp with time zone:3");

        assertThat(reconciliationConstraintDefinition(
          connection,
          "AccountMailDeliveryReconciliation_purpose_check"
        ))
          .contains("EMAIL_VERIFICATION")
          .contains("PASSWORD_RESET");
        assertThat(reconciliationConstraintDefinition(
          connection,
          "AccountMailDeliveryReconciliation_decision_check"
        ))
          .contains("CONFIRMED_SENT")
          .contains("CONFIRMED_NOT_SENT");
        assertThat(reconciliationConstraintDefinition(
          connection,
          "AccountMailDeliveryReconciliation_evidence_source_check"
        ))
          .contains(
            "PROVIDER_CONSOLE",
            "PROVIDER_SUPPORT",
            "MAIL_LOG",
            "RECIPIENT_CONFIRMATION",
            "OTHER"
          );
        assertThat(reconciliationConstraintDefinition(
          connection,
          "AccountMailDeliveryReconciliation_prior_state_check"
        ))
          .contains("INDETERMINATE")
          .contains("priorErrorCode");
        assertThat(reconciliationConstraintDefinition(
          connection,
          "AccountMailDeliveryReconciliation_action_check"
        ))
          .contains(
            "DELIVERY_CONFIRMED_SENT",
            "VERIFICATION_REPLACED",
            "PASSWORD_RESET_REINITIATION_REQUIRED",
            "successorDeliveryId"
          );
        assertThat(reconciliationConstraintDefinition(
          connection,
          "AccountMailDeliveryReconciliation_text_check"
        ))
          .contains("evidenceReference")
          .contains("reason")
          .contains("requestId")
          .contains("500")
          .contains("200");

        assertThat(queryString(connection, """
          SELECT "id" || ':' || "code" || ':' || "module"
          FROM "Permission"
          WHERE "code" = 'account.mail.reconciliation.manage'
          """))
          .isEqualTo(
            "permission-account-mail-reconciliation-manage:" +
              "account.mail.reconciliation.manage:USER"
          );
        assertThat(queryStrings(connection, """
          SELECT grant_row."id" || ':' || role."id" || ':' || role."code"
          FROM "RolePermission" grant_row
          JOIN "RoleDefinition" role ON role."id" = grant_row."roleId"
          JOIN "Permission" permission ON permission."id" = grant_row."permissionId"
          WHERE permission."code" = 'account.mail.reconciliation.manage'
          ORDER BY role."code"
          """))
          .containsExactly("rp-admin-account-mail-reconciliation-manage:role-admin:ADMIN");
        assertThat(queryStrings(connection, """
          SELECT grant_row."id" || ':' || template."id" || ':' || template."code"
          FROM "RoleTemplatePermission" grant_row
          JOIN "RoleTemplate" template ON template."id" = grant_row."roleTemplateId"
          JOIN "Permission" permission ON permission."id" = grant_row."permissionId"
          WHERE permission."code" = 'account.mail.reconciliation.manage'
          ORDER BY template."code"
          """))
          .containsExactly(
            "rtp-administrator-account-mail-reconciliation-manage:" +
              "role-template-administrator:ADMINISTRATOR",
            "rtp-support-account-mail-reconciliation-manage:role-template-support:SUPPORT"
          );
      }
    }
  }

  @Test
  void productionMigrationContainsReferenceDataButNoAccountsOrDemoRecords() throws Exception {
    ClassPathResource migration = new ClassPathResource("db/migration/V2__commercial_seed.sql");

    assertThat(migration.exists()).isTrue();

    String sql = migration.getContentAsString(StandardCharsets.UTF_8);
    assertThat(sql)
      .contains("INSERT INTO \"Permission\"")
      .contains("INSERT INTO \"RoleDefinition\"")
      .contains("INSERT INTO \"QuotaPlan\"")
      .contains("INSERT INTO \"AdminMenu\"")
      .contains("role-admin")
      .contains("role-tester")
      .contains("role-user")
      .contains("quota-admin-full")
      .contains("quota-tester-full")
      .contains("quota-free")
      .doesNotContain("INSERT INTO \"User\"")
      .doesNotContain("INSERT INTO \"PlayerProfile\"")
      .doesNotContain("INSERT INTO \"DeploymentTarget\"")
      .doesNotContain("INSERT INTO \"PipelineRun\"")
      .doesNotContain("INSERT INTO \"DeploymentRecord\"");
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
        assertThat(queryString(connection, "SELECT COUNT(*)::text FROM \"User\""))
          .isEqualTo("0");
        assertThat(queryString(connection, "SELECT COUNT(*)::text FROM \"DeploymentRecord\""))
          .isEqualTo("0");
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
        assertThat(queryStrings(connection, """
          SELECT plan."code" || ':' || revision."revisionNo"::text || ':' || revision."lifecycle"
          FROM "QuotaPlanRevision" revision
          JOIN "QuotaPlan" plan ON plan."id" = revision."quotaPlanId"
          ORDER BY plan."code", revision."revisionNo"
          """))
          .containsExactly(
            "ADMIN_FULL:1:DRAFT", "ADMIN_FULL:2:DRAFT",
            "FREE:1:DRAFT", "FREE:2:DRAFT",
            "TESTER_FULL:1:DRAFT", "TESTER_FULL:2:DRAFT"
          );
        assertThat(queryStrings(connection, """
          SELECT profile."code" || ':' || revision."revisionNo"::text || ':' || revision."lifecycle"
          FROM "ModelProfileRevision" revision
          JOIN "ModelProfile" profile ON profile."id" = revision."modelProfileId"
          ORDER BY profile."code"
          """))
          .containsExactly("FAST_LOCAL:1:DRAFT", "STANDARD_LOCAL:1:DRAFT");
        assertThat(queryStrings(connection, """
          SELECT policy."code" || ':' || release."releaseNo"::text || ':' || release."lifecycle"
          FROM "GenerationPolicyRelease" release
          JOIN "GenerationPolicy" policy ON policy."id" = release."generationPolicyId"
          ORDER BY policy."code"
          """))
          .containsExactly("BASELINE:1:DRAFT");
        assertThat(queryStrings(connection, "SELECT \"code\" FROM \"Permission\" ORDER BY \"code\""))
          .containsExactlyElementsOf(PermissionCatalog.codes());
        assertThat(queryStrings(connection, "SELECT \"code\" FROM \"ClientApplication\" ORDER BY \"code\""))
          .containsExactly("ADMIN_CONSOLE", "PLAYER_WEB");
        assertThat(queryStrings(connection, """
          SELECT menu."code"
          FROM "ClientMenu" menu
          JOIN "ClientApplication" application ON application."id" = menu."clientApplicationId"
          WHERE application."code" = 'ADMIN_CONSOLE'
          ORDER BY menu."code"
          """))
          .contains("quota", "reference-data", "test-console");
        assertThat(queryStrings(connection, "SELECT \"code\" FROM \"RoleTemplate\" ORDER BY \"code\""))
          .containsExactly("ADMINISTRATOR", "PLAYER_BASELINE", "SUPPORT");
        assertThat(queryString(connection, """
          SELECT COUNT(*)::text
          FROM "ClientMenu" m
          LEFT JOIN "Permission" p ON p."code" = m."requiredPermissionCode"
          WHERE m."requiredPermissionCode" IS NOT NULL AND p."id" IS NULL
          """))
          .isEqualTo("0");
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
            "accounts:account.read",
            "adventures:adventure.read"
          );
        String permissionCount = queryString(connection, "SELECT COUNT(*)::text FROM \"Permission\"");
        assertThat(queryStrings(connection, """
          SELECT r."code" || ':' || COUNT(*)::text
          FROM "RolePermission" rp
          JOIN "RoleDefinition" r ON r."id" = rp."roleId"
          GROUP BY r."code"
          ORDER BY r."code"
          """))
          .containsExactly("ADMIN:" + permissionCount, "TESTER:6", "USER:5");
        assertThat(queryStrings(connection, """
          SELECT permission."code"
          FROM "RoleTemplatePermission" grant_row
          JOIN "RoleTemplate" template ON template."id" = grant_row."roleTemplateId"
          JOIN "Permission" permission ON permission."id" = grant_row."permissionId"
          WHERE template."code" = 'SUPPORT'
          ORDER BY permission."code"
          """))
          .contains("account.read", "account.support.manage", "adventure.read", "feature.manage");
        assertThat(queryStrings(connection, """
          SELECT application."code" || ':' || menu."code"
          FROM "RoleTemplateMenuGrant" grant_row
          JOIN "RoleTemplate" template ON template."id" = grant_row."roleTemplateId"
          JOIN "ClientMenu" menu ON menu."id" = grant_row."menuId"
          JOIN "ClientApplication" application ON application."id" = menu."clientApplicationId"
          WHERE template."code" = 'ADMINISTRATOR'
            AND menu."code" IN ('content-governance', 'content-governance-safety')
          ORDER BY application."code", menu."code"
          """))
          .containsExactly(
            "ADMIN_CONSOLE:content-governance",
            "ADMIN_CONSOLE:content-governance-safety"
          );
        assertThat(queryStrings(connection, """
          SELECT application."code" || ':' || menu."code"
          FROM "RoleTemplateMenuGrant" grant_row
          JOIN "RoleTemplate" template ON template."id" = grant_row."roleTemplateId"
          JOIN "ClientMenu" menu ON menu."id" = grant_row."menuId"
          JOIN "ClientApplication" application ON application."id" = menu."clientApplicationId"
          WHERE template."code" = 'SUPPORT'
          ORDER BY application."code", menu."code"
          """))
          .containsExactly("ADMIN_CONSOLE:accounts", "ADMIN_CONSOLE:adventures");
      }
    }
  }

  @Test
  void v32BackfillsAttemptEphemeralRevisionFromV31ProviderRequest() throws Exception {
    try (PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
      postgres.start();

      Flyway.configure()
        .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .locations("classpath:db/migration")
        .target("31")
        .load()
        .migrate();

      try (Connection connection = DriverManager.getConnection(
        postgres.getJdbcUrl(),
        postgres.getUsername(),
        postgres.getPassword()
      ); Statement statement = connection.createStatement()) {
        statement.executeUpdate("""
          INSERT INTO "User" ("id", "nickname", "updatedAt")
          VALUES ('v32-backfill-user', 'V32 backfill fixture', CURRENT_TIMESTAMP)
          """);
        statement.executeUpdate("""
          INSERT INTO "GenerationAttempt" (
            "id", "adventureId", "accountId", "commandId", "expectedVersion", "kind", "status",
            "modelProfileRevisionId", "generationPolicyReleaseId", "createdAt", "updatedAt"
          ) VALUES (
            'v32-backfill-attempt', NULL, 'v32-backfill-user', 'v32-backfill-command', 0,
            'CUSTOM_WORLD', 'STARTED', 'model-profile-standard-local-r1',
            'generation-policy-baseline-r1', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
          )
          """);
        statement.executeUpdate("""
          INSERT INTO "GenerationProviderRequest" (
            "attemptId", "requestNo", "modelProfileRevisionId", "ephemeralModelProfileRevisionId",
            "providerRouteCode", "status", "startedAt", "updatedAt"
          ) VALUES (
            'v32-backfill-attempt', 1, 'model-profile-standard-local-r1',
            'test-ephemeral-v32-backfill', 'test-ephemeral', 'STARTED',
            CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
          )
          """);

        assertThat(queryString(connection, """
          SELECT COUNT(*)::text
          FROM information_schema.columns
          WHERE table_schema = 'public'
            AND table_name = 'GenerationAttempt'
            AND column_name = 'ephemeralModelProfileRevisionId'
          """))
          .as("the V32 column does not exist before the upgrade")
          .isEqualTo("0");
      }

      Flyway.configure()
        .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .locations("classpath:db/migration")
        .target("32")
        .load()
        .migrate();

      try (Connection connection = DriverManager.getConnection(
        postgres.getJdbcUrl(),
        postgres.getUsername(),
        postgres.getPassword()
      )) {
        assertThat(queryString(connection, """
          SELECT "ephemeralModelProfileRevisionId"
          FROM "GenerationAttempt"
          WHERE "id" = 'v32-backfill-attempt'
          """))
          .isEqualTo("test-ephemeral-v32-backfill");
        assertThat(queryString(connection, """
          SELECT data_type || ':' || is_nullable
          FROM information_schema.columns
          WHERE table_schema = 'public'
            AND table_name = 'GenerationAttempt'
            AND column_name = 'ephemeralModelProfileRevisionId'
          """))
          .isEqualTo("text:YES");
        assertThat(queryString(connection, """
          SELECT pg_get_constraintdef(oid)
          FROM pg_constraint
          WHERE conrelid = '"GenerationAttempt"'::regclass
            AND conname = 'GenerationAttempt_ephemeral_revision_shape'
          """))
          .contains("ephemeralModelProfileRevisionId")
          .contains("test-ephemeral-%");
        assertThat(queryString(connection, """
          SELECT success::text
          FROM flyway_schema_history
          WHERE version = '32'
          """))
          .isEqualTo("true");
      }
    }
  }

  private static String queryString(Connection connection, String sql) throws Exception {
    try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
      assertThat(result.next()).as("query returned a row: %s", sql).isTrue();
      return result.getString(1);
    }
  }

  private static String reconciliationConstraintDefinition(
    Connection connection,
    String constraintName
  ) throws Exception {
    return queryString(connection, """
      SELECT pg_get_constraintdef(oid)
      FROM pg_constraint
      WHERE conrelid = '"AccountMailDeliveryReconciliation"'::regclass
        AND conname = '%s'
      """.formatted(constraintName));
  }

  private static String migrationSql(String location) throws Exception {
    ClassPathResource migration = new ClassPathResource(location);
    assertThat(migration.exists()).as("migration %s exists", location).isTrue();
    return migration.getContentAsString(StandardCharsets.UTF_8);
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

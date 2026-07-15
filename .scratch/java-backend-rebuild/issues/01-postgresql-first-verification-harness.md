Status: ready-for-agent
Implementation: complete
Milestone: M1
User stories: US-44, US-51, US-53

# Establish a PostgreSQL-first M1 verification harness

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Create the shared verification foundation required by every later vertical slice. The normal integration suite must start the real Java application with an empty PostgreSQL container, run Flyway, and expose deterministic seams for external adapters and application time. Add clean OpenAPI generation and access-metadata drift checks so later slices can prove their full contract rather than relying on H2 or handwritten fake persistence.

## Acceptance criteria

- [x] Current Java tests are green and all date-sensitive behavior uses an injected application Clock rather than the wall clock.
- [x] A Testcontainers PostgreSQL suite runs Flyway from an empty database and verifies quoted identifiers, enums, JSONB, and required baseline Reference Data.
- [x] The PostgreSQL suite runs by default in the documented M1 verification command and is not silently skipped when Docker is available.
- [x] H2 and Fake Mapper tests, if retained, are explicitly fast tests and are not treated as milestone integration evidence.
- [x] A deterministic Fake LLM adapter seam can return successful, malformed, failed, slow, and cancelled responses without a paid provider.
- [x] Java OpenAPI can be generated from a clean build and a drift check detects uncommitted contract changes.
- [x] A baseline endpoint-to-Permission/menu validation detects unknown references and supports future protected endpoints.
- [x] CI/local commands and failure diagnostics are documented and produce traceable reports.

## Blocked by

None - can start immediately.

## Comments

Resolved on 2026-07-16.

- `mvn -f apps/server-java/pom.xml test`: 23 tests passed, including real Spring Boot HTTP and two PostgreSQL 16 Testcontainers suites.
- `INTAVERN_OPENAPI_SKIP_JAVA_TEST=true npm run openapi:check`: committed Java contract and generated TypeScript client match.
- `npm run build` and `npm run build:admin`: Player Web and Admin production builds passed.
- The PostgreSQL harness exposed and fixed the missing `AuthSession.accessTokenExpiresAt` migration and primitive MyBatis constructor aliases that fake persistence had hidden.
- Access validation proves the Java catalog, migrated Permission rows, menu references, and Sa-Token endpoint annotations agree; runtime Sa-Token cutover remains in Issue 02.
- Post-review hardening routes API timestamps, quota-window evaluation, registration assignments, session audit timestamps, and profile/admin updates through the injected application Clock.

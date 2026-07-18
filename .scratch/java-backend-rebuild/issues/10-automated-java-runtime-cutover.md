Status: needs-triage
Milestone: M1
User stories: US-44, US-53, US-56, US-57

# Execute the automated Java runtime cutover

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Turn the verified M1 journey into the default local runtime with a fully automated stop-the-world cutover. The workflow must preflight, lock maintenance, stop applications, create a recovery point, run all build/test gates, migrate/backfill, validate durable data, revoke old Authentication Sessions, start Java/Web/Admin, smoke the journey, and report checkpoints without automatic Nest rollback.

## Acceptance criteria

- [ ] The cutover supports dry-run, checkpointed resume, normal execution, and a separate explicit restore command.
- [ ] Failure after maintenance begins leaves application services stopped with a clear report and never automatically starts NestJS or restores data.
- [ ] Preflight validates configuration, tools, storage, database, recovery target, and unsafe Test Console settings.
- [ ] Build gate runs Java PostgreSQL integration tests, Fake LLM E2E, generated client drift, Permission/menu drift, Player build, Admin build, and responsive Playwright M1 journey.
- [ ] Migration preserves required durable records, quarantines invalid records with a report, revokes legacy Authentication Sessions, and rebuilds derived projections.
- [ ] Count, constraint, sampled-content, schema-version, backup, and smoke results are attached to the final report.
- [ ] Compose and local scripts expose Java as the only runtime path and stop rendering or building NestJS.
- [ ] Java exposes Actuator/Micrometer, structured logs, trace correlation, and capability health required for M1 operation.
- [ ] The complete workflow is rehearsed for success, failure-stop, resume, and explicit restore before M1 is marked complete.

## Implementation Notes

- Added `scripts/java-cutover.mjs` as the Java-only checkpointed state machine. It supports `--dry-run`, `--resume`, normal execution, and explicit `--restore` without an automatic NestJS start or database restore.
- State and reports are written atomically under `STACK_RUNTIME_DIR`; failures after `maintenance-lock` best-effort stop application processes and preserve the lock for operator inspection.
- Added `scripts/stack-stop-apps.sh` so cutover can stop API/Web/Admin processes while leaving PostgreSQL, Redis and MinIO available for backup and migration.
- Added PostgreSQL/MinIO recovery-point verification, Flyway bootstrap, session revocation, migration quarantine and validation SQL.
- Migration reconciliation resets stale Generation Job leases/provider requests for Java recovery; validation emits durable counts, content samples, schema version, and zero-violation checks for sessions and orphaned records.
- The migration phase enables a Java `migration-only` runner that closes the Spring context after Flyway and startup import runners complete; the cutover process cannot hang after a successful migration.
- Compose preflight now receives the rendered stack configuration as environment, so interpolation is checked against the selected local stack rather than shell defaults.
- Added Java maintenance-lock enforcement, Actuator/Micrometer endpoints, structured trace-aware console logs, and Java-only stack deployment/config rendering.
- The responsive M1 command is intentionally required through `CUTOVER_E2E_COMMAND`; the repository still needs the full Java-backed Playwright journey before this Issue can move to a completion state.

## Verification Notes

- `scripts/java-cutover.test.mjs` covers argument safety, dry-run immutability, stage planning and failure-stop checkpoint semantics.
- Java `MaintenanceModeFilterTest` covers write rejection and health/readiness access during maintenance.
- Docker-backed PostgreSQL, backup, MinIO and full Playwright gates require the local runtime and are not claimed until rehearsed.
- The repository-level implementation and focused gates pass, but a configured `CUTOVER_E2E_COMMAND`, real backup/restore rehearsal, and responsive Playwright evidence are still required before this issue can be marked complete.

## Blocked by

- [Issue 09](09-responsive-adventure-query-state.md)

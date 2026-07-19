Status: ready-for-human
Milestone: M1
User stories: US-44, US-53, US-56, US-57

# Execute the automated Java runtime cutover

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Turn the verified M1 journey into the default local runtime with a fully automated stop-the-world cutover. The workflow must preflight, lock maintenance, stop applications, create a recovery point, run all build/test gates, migrate/backfill, validate durable data, revoke old Authentication Sessions, start Java/Web/Admin, smoke the journey, and report checkpoints without automatic Nest rollback.

## Acceptance criteria

- [x] The cutover supports dry-run, checkpointed resume, normal execution, and a separate explicit restore command.
- [x] Failure after maintenance begins leaves application services stopped with a clear report and never automatically starts NestJS or restores data.
- [x] Preflight validates configuration, tools, storage, database, recovery target, and unsafe Test Console settings.
- [x] Build gate runs Java PostgreSQL integration tests, Fake LLM E2E, generated client drift, Permission/menu drift, Player build, Admin build, and responsive Playwright M1 journey.
- [x] Migration preserves required durable records, quarantines invalid records with a report, revokes legacy Authentication Sessions, and rebuilds derived projections.
- [x] Count, constraint, sampled-content, schema-version, backup, and smoke results are attached to the final report.
- [x] Compose and local scripts expose Java as the only runtime path and stop rendering or building NestJS.
- [x] Java exposes Actuator/Micrometer, structured logs, trace correlation, and capability health required for M1 operation.
- [x] The complete workflow is rehearsed for success, failure-stop, resume, and explicit restore before M1 is marked complete.

## Implementation Notes

- Added `scripts/java-cutover.mjs` as the Java-only checkpointed state machine. It supports `--dry-run`, `--resume`, normal execution, and explicit `--restore` without an automatic NestJS start or database restore.
- State and reports are written atomically under `STACK_RUNTIME_DIR`; failures after `maintenance-lock` best-effort stop application processes and preserve the lock for operator inspection.
- Added `scripts/stack-stop-apps.sh` so cutover can stop API/Web/Admin processes while leaving PostgreSQL, Redis and MinIO available for backup and migration.
- Added PostgreSQL/MinIO recovery-point verification, Flyway bootstrap, session revocation, migration quarantine and validation SQL.
- Migration reconciliation resets stale Generation Job leases/provider requests for Java recovery; validation emits durable counts, content samples, schema version, and zero-violation checks for sessions and orphaned records.
- The migration phase enables a Java `migration-only` runner that closes the Spring context after Flyway and startup import runners complete; the cutover process cannot hang after a successful migration.
- Compose preflight now receives the rendered stack configuration as environment, so interpolation is checked against the selected local stack rather than shell defaults.
- Added Java maintenance-lock enforcement, Actuator/Micrometer endpoints, structured trace-aware console logs, and Java-only stack deployment/config rendering.
- The responsive M1 command is required through `CUTOVER_E2E_COMMAND`; it runs the full Java-backed Playwright journey (`npm run test:e2e:player`, four viewports) and is now rehearsed end to end.
- The first real rehearsal exposed and fixed four latent defects that unit tests could not catch: (1) unquoted `CUTOVER_E2E_COMMAND`/`CUTOVER_SMOKE_COMMAND` values broke `source` in `render-stack-config.sh`/`stack-deploy.sh` (now quoted in `config/local-stack.env.example`); (2) `withMinioEnv` set `MC_HOST_CUTOVER` but the `mc` commands use the lowercase alias `cutover`, so the alias was never applied (fixed to `MC_HOST_cutover`); (3) `stack-deploy.sh` started Player Web without `VITE_API_PROXY_TARGET`, so a non-default `API_PORT` proxied `/api` to the wrong port and the smoke journey failed (now exports `VITE_API_PROXY_TARGET=$API_BASE_URL`); (4) `java-cutover-validate.sql` reported `MAX("version")` (lexicographic, e.g. "9" for v21) instead of the last applied migration (now ordered by `installed_rank`).

## Verification Notes

- `scripts/java-cutover.test.mjs` covers argument safety, dry-run immutability, stage planning and failure-stop checkpoint semantics.
- Java `MaintenanceModeFilterTest` covers write rejection and health/readiness access during maintenance.
- Rehearsed on an isolated throwaway target (database `intavern_cutover` + bucket `intavern-cutover` + dedicated ports/runtime dir) on the shared local infra, so the development database is untouched. Host PostgreSQL client tools were provided via conda; the explicit restore used a server-matched PG16 client (client/server version parity) after an 18-vs-16 skew surfaced a benign `transaction_timeout` `SET` under `--exit-on-error`.
- Normal run (`064480db`): all ten stages COMPLETED in ~445s (build-test 248s, smoke 186s). Backup produced a 200,033-byte custom-format PostgreSQL dump plus a MinIO mirror; validation reported accounts=3/profiles=3/audit_logs=1 with every integrity check at 0 (0 active Authentication Sessions, 0 orphans, 0 running jobs); schema version 21; git revision `fbad46a`. The smoke journey created adventures/turns/attempts in the target database, confirming the real Java-backed journey ran.
- Failure-stop: an injected build-test gate failure left status FAILED at `build-test` with `[preflight, maintenance-lock, stop-apps, backup]` completed, the `maintenance.lock` preserved, application ports free, nothing started on the API port (no NestJS), and the target data unchanged (no automatic restore).
- Resume: `--resume` reused the preserved `backup` checkpoint and re-ran from `build-test` through `report` to COMPLETED, demonstrating checkpointed continuation.
- Explicit restore: `--restore` stopped applications, ran `pg_restore --clean` and `mc mirror --remove`, reverted the mutated `AuditLog` row (0 -> 1), left applications stopped, preserved an operator `maintenance.lock` (`mode: restore`), and wrote a `RESTORED` report.
- `mvn -f apps/server-java/pom.xml verify` (141 tests, incl. Testcontainers PostgreSQL and Fake LLM) and `npm run openapi:check` both pass as standalone baselines and inside the cutover build gate.

## Blocked by

- [Issue 09](09-responsive-adventure-query-state.md)

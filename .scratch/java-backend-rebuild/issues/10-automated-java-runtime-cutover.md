Status: ready-for-agent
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

## Blocked by

- [Issue 09](09-responsive-adventure-query-state.md)

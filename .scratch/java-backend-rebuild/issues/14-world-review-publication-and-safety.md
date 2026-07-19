Status: ready-for-human
Milestone: M2
User stories: US-27, US-29, US-30, US-31, US-32, US-45, US-47

# Review, publish, and safety-block World Revisions

## Implementation Notes

- Added append-oriented Publication Review and Safety Block Event workflows with optimistic versions, bounded evidence, independent permissions, step-up, and AuditLog records.
- Public catalog eligibility now requires an ACTIVE approved Revision with no current Safety Block. Private creator use remains owner-scoped and also respects immediate blocks.
- Safety Block fails in-flight Generation Attempts with `WORLD_SAFETY_BLOCKED`, releases reservations, closes jobs/provider requests, and leaves Adventure/Turn history unchanged.
- Official Git imports remain idempotent, reject same-revision drift, run baseline safety assessment, and receive a non-editable official publication approval.
- Added the Admin Content Governance queue/detail/decision workspace; no endpoint permits free-form official manifest editing.

## Verification Notes

- `WorldGovernanceIntegrationTest` passed 4/4 against PostgreSQL 16 through Testcontainers before the final review fixes. It covers concurrent submission, private/public catalog visibility, block precedence, clear recovery, independent safety Permission, stale step-up rejection, and an in-flight provider/block race without Adventure or Turn mutation.
- The first PostgreSQL run exposed and fixed a real custom-World insert defect: the `activatedAt` `CASE` parameter needed an explicit `TIMESTAMP` cast. The same integration suite passes after the fix.
- The complete non-container Java test selection passes. Admin Vitest passes 6/6, Player Vitest passes 9/9, both frontend builds pass, API client typecheck and static OpenAPI drift checks pass, and `git diff --check` is clean.
- Browser acceptance passes at 1440x900 and 390x844 using bounded mock API responses: queue filters and rows render, detail comparison remains contained, the mobile table scrolls within its wrapper without page overflow, the navigation drawer works, decision controls enable from valid evidence, and a 409 response produces the conflict alert.
- Final dual-axis review found and closed stale-snapshot lock ordering, missing after-commit provider cancellation, Administrator template menu grants, and a stale Flyway Permission-count assertion. Both reviewers confirmed the P1 findings closed with no new P0/P1.
- After those final fixes, Java compile/package, focused governance unit tests, the complete non-container test selection, and static Flyway tests pass.
- The previously-deferred Docker rerun is now closed: `mvn -f apps/server-java/pom.xml verify` passes end to end on PostgreSQL 16 Testcontainers (exit 0), including `WorldGovernanceIntegrationTest` (4/4 - concurrent submission, private/public catalog visibility, block precedence and clear recovery, independent safety Permission with stale step-up rejection, and an in-flight provider/block race that fails the attempt with `WORLD_SAFETY_BLOCKED` while leaving Adventure/Turn history unchanged) and `FlywaySchemaTest` (4/4 - the final Permission/menu migration). The lock/menu migration changes are therefore validated against a real database, alongside the new `CustomWorldUploadIntegrationTest` (5/5).

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Complete World governance for user and official content. Import official revisions from version-controlled manifests, manage public catalog eligibility through Publication Review, and provide an independent immediate Safety Block that prevents processing or use without rewriting immutable content or existing Turn history.

## Acceptance criteria

- [x] Official Git manifests import, validate, version, and report drift idempotently without Admin becoming a free-form official content editor.
- [x] Publication Review has explicit submit, review, approve, reject, withdraw, and audit behavior separate from automated safety checks.
- [x] Only approved, active, non-blocked Revisions enter the public catalog; private creator access follows its separate policy.
- [x] Safety Block can immediately prevent new Adventure selection and generation for affected content through a dedicated Permission and Audit record.
- [x] Blocking a Revision does not silently change an Adventure lifecycle, rewrite a pinned Revision, or mutate committed Turns; affected attempts fail with an explicit capability reason.
- [x] Review and block actions use bounded task workflows, step-ready audit metadata, and no direct database edits.
- [x] Content Governance UI is responsive and handles queues, detail comparison, evidence, decisions, and conflict states.
- [x] Tests cover official import, private/public visibility, concurrent review, block precedence, unblock, pinned Adventure behavior, and authorization.

## Blocked by

- [Issue 06](06-authoritative-adventure-rules.md)
- [Issue 13](13-private-custom-world-revisions.md)

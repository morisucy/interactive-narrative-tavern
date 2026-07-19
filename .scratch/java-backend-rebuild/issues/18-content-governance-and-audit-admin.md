Status: ready-for-agent
Milestone: M2
User stories: US-30, US-31, US-43, US-45, US-47, US-55

# Deliver Content Governance and Audit Admin workspaces

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Deliver the Admin workspaces for World/Revision review, Publication Review, Safety Block, upload cases, and searchable Audit. The workflows must surface immutable evidence and bounded decisions without becoming a database editor or allowing an administrator to rewrite Adventure history.

## Acceptance criteria

- [ ] Content queues separate automated validation, Publication Review, Safety Block, upload failure, and pinned-Adventure impact.
- [ ] Authorized reviewers can make supported decisions with reason/evidence while immutable source revisions remain unchanged.
- [ ] Safety actions require dedicated Permission and produce immediate, visible capability effects and Audit records.
- [ ] Audit search covers actor, action, target, time, result, traceId, Permission, step state, and relevant correlation ids.
- [ ] Raw LLM payload visibility is separately protected and defaults to redacted summaries.
- [ ] Admin cannot edit Turn content, Adventure state, database rows, official manifest content, or arbitrary object-storage data.
- [ ] Responsive queue/detail views remain usable on phone and preserve comparison context on wider screens.
- [ ] Tests cover queue membership, review races, safety precedence, redaction, authorization, pagination, filtering, and audit completeness.

## Blocked by

- [Issue 14](14-world-review-publication-and-safety.md)
- [Issue 16](16-player-support-and-access-admin.md)

## Implementation notes (partial — backend Audit query slice)

This increment lands the read side of the Audit surface only; the governance
queues, review/safety decision workflows, and their Admin UI are still
outstanding. The Audit query now has both a backend API and an Admin page.

- Added the `audit.read` Permission (`PermissionCatalog.AUDIT_READ`) seeded by
  Flyway `V24__audit_read_permission.sql` and granted to `role-admin` and the
  `role-template-administrator` template.
- Added `GET /api/v1/admin/audit-logs` (`@SaCheckPermission(audit.read)`): a
  read-only, paginated query over the immutable `AuditLog` rows that sensitive
  commands already append (role assign/revoke, account disable/restore).
- Filters: `actor` (operator), `target` (target id), `action`, and a
  `from`/`to` ISO-8601 instant range; results are newest-first with total count.
  Malformed timestamps and inverted ranges return `400 VALIDATION_FAILED`.
- The projection carries action metadata only (`detailJson` as text); LLM raw
  prompt/response content is never stored in `AuditLog`, so it cannot leak here.
- OpenAPI contract + generated TS client regenerated; the contract test's
  bidirectional catalog check confirms `audit.read` is both seeded and enforced.

### Admin UI (Audit workspace)

- New `apps/admin` page `AuditLogs.tsx` at route `/audit-logs`, guarded by
  `RequirePermission audit.read`; wired via `api.getAuditLogs` +
  `useAuditLogsQuery` (TanStack Query) to the endpoint above.
- Filters (operator / target / action / from / to) with `datetime-local`
  normalised to ISO instants, plus newest-first paging (prev/next + total).
- Responsive: desktop table and phone card list, matching the Accounts page
  pattern; detail shows action metadata only.
- Nav is display-only: Flyway `V25__audit_admin_menu.sql` seeds the
  `audit-logs` `ClientMenu` (requiredPermissionCode `audit.read`) and grants it
  to `role-admin` (`RoleMenuGrant`) and the administrator template
  (`RoleTemplateMenuGrant`). Security stays with the Permission + route guard.

Still outstanding for this Issue (not delivered here): the Content Governance
queues (validation / Publication Review / Safety Block / upload-failure /
pinned-Adventure impact), reviewer decision + safety actions, separately
protected raw-LLM viewing (Issue 25), and the responsive Admin UI. Acceptance
boxes remain unchecked because each spans more than this backend slice.

## Verification notes (partial)

- `AdminAuditLogQueryIntegrationTest` (PostgreSQL Testcontainers, real HTTP) 3/3:
  - `exposesAuditTrailFilterableByActorTargetAndAction` — performs a role
    assign+revoke, then asserts newest-first ordering, actor/target/action/
    traceId/createdAt fields, action-metadata detail, and actor/action/target
    filtering.
  - `rejectsInvalidTimeRange` — bad `from` format and inverted `from`/`to` both
    return 400.
  - `deniesAuditQueryForAccountsWithoutAuditRead` — a player token gets 403.
- `FlywaySchemaTest` updated and green: `RolePermission` count `ADMIN:19`,
  `Permission` code set stays equal to `PermissionCatalog.codes()`.
- `OpenApiContractTest` 2/2 with contract regenerated.
- Admin UI: `npm run build` (tsc + vite) green, `vitest` 6/6 green; the audit
  page typechecks against the generated client. FlywaySchemaTest 4/4 after V25
  (ClientMenu→Permission referential-integrity check passes for `audit.read`).
  Browser E2E across the four viewports is an honest follow-up (no Playwright
  suite exists for `apps/admin` yet).
- Command: `TMPDIR="$PWD/.runtime-cutover/tmp" mvn -f apps/server-java/pom.xml -Dtest=AdminAuditLogQueryIntegrationTest,AdminControllerTest,FlywaySchemaTest test`.

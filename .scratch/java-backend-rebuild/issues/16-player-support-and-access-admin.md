Status: ready-for-agent
Milestone: M2
User stories: US-08, US-09, US-10, US-41, US-42, US-43, US-44, US-55

# Deliver Player Support and Access Admin workspaces

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Replace the generic Users/Sessions Admin pages with Player Support and Access and Features workspaces. Support staff can inspect and invoke bounded Account, Authentication Session, Adventure, Role, Feature, and menu commands; access administrators can create Roles from templates and configure Permissions and per-client navigation without frontend-only authorization.

## Implementation Notes

- Added a permission-gated Player Support account lifecycle command pair: `POST /api/v1/admin/accounts/{accountId}/disable` and `.../restore`, guarded by a new `account.support.manage` Permission (catalog + `V23` seed granted to the ADMIN role and ADMINISTRATOR Role Template; every catalog Permission stays enforced by an endpoint).
- Disable sets the Account to `DISABLED` (an existing `UserStatus` value the auth login guard already rejects) and revokes its active Authentication Sessions, so both new logins and in-flight sessions are refused; restore returns it to `ACTIVE`. The command cannot set passwords, mint tokens, impersonate, or edit Adventure state, and refuses to disable the acting operator's own Account.
- Both commands require a bounded non-blank reason and append an `AuditLog` record with actor, action, target, requestId/traceId, reason, and outcome.
- The OpenAPI contract and generated TypeScript client were regenerated for the two endpoints; the Flyway RolePermission drift assertion was updated (ADMIN 17 -> 18).
- Added a read-only Player Support diagnostics endpoint `GET /api/v1/admin/adventures/{adventureId}/attempts` (guarded by the existing `adventure.read` Permission) that projects each Generation Attempt's status, kind, timing/duration, pinned model-profile and generation-policy versions, quota reservation status, failure code, provider-request count, and recovery timestamps - deliberately omitting the prompt snapshot and provider failure message so LLM raw content is never exposed through support.
- Admin UI (partial): the Accounts page now surfaces a `account.support.manage`-gated disable/restore action (`api.disableAccount`/`restoreAccount` + `useDisableAccountMutation`/`useRestoreAccountMutation`), prompting for the required audit reason and rendering in both the desktop table and phone card. The button is hidden without the Permission; the endpoint stays the security boundary.
- Admin UI (partial): the Adventures page now has an expandable, per-Adventure Generation Attempt diagnostics panel (`api.getAdventureAttempts` + `useAdventureAttemptsQuery`) showing status/kind/version, pinned model-profile and generation-policy ids, provider model, token counts, quota reservation, failure code, provider-request count, duration and timestamps - responsive (desktop table / phone cards) and explicitly excluding LLM raw content.
- Authentication Session management: `GET /api/v1/admin/accounts/{accountId}/sessions` and `POST .../sessions/{sessionId}/revoke` (both `account.support.manage`, reusing the existing Permission so no new migration) list an account's sessions - id, status, ip, userAgent, deviceInfo and timestamps, deliberately excluding the session/refresh token hashes so support can never see or mint credentials - and revoke one specific session with a required audit reason (`ACCOUNT_SESSION_REVOKED`). Revoking a session that does not belong to the account returns 404. Surfaced in the Accounts page as an expandable per-account sessions panel with a per-session revoke button (responsive).
- Read-only Access catalog: `GET /api/v1/admin/access/catalog` (guarded by the existing `access.role.assign` Permission, no new migration) returns every role with its name, system flag, live assignment count and granted permission codes, plus the full Permission catalog (code/name/module). This is the "who can do what" read surface; it is strictly read-only and the Java Permission - not any menu - remains the authorization boundary. Surfaced as the `apps/admin` `访问控制` page (route `/access-control`, `RequirePermission access.role.assign`): role cards with permission chips and the permission catalog grouped by module (responsive). Flyway `V26__access_admin_menu.sql` seeds the display-only `access-control` ClientMenu (requiredPermissionCode `access.role.assign`) granted to `role-admin` and the administrator template.

## Verification Notes

- `AccountSupportAdminIntegrationTest` (PostgreSQL Testcontainers) passes 4/4: disable revokes the target's active session (subsequent `/account/me` is 401) and blocks re-login (403) with an `ACCOUNT_DISABLED` audit row and zero active sessions; restore re-activates and re-login succeeds with an `ACCOUNT_RESTORED` audit row; an account without `account.support.manage` is denied (403); disabling the acting operator's own account is refused (403); a blank reason is rejected (400).
- `FlywaySchemaTest` (4/4), `AdminControllerTest` (2/2), and `OpenApiContractTest` (catalog/enforcement + committed contract) pass with the new Permission and endpoints.
- `AdminAdventureAttemptsIntegrationTest` (PostgreSQL Testcontainers) passes 3/3: an Adventure with a SUCCEEDED opening and a FAILED choice yields two diagnostics rows with correct status/kind/version/quota/failureCode and a computed duration; the JSON never contains `promptSnapshot`/`failureMessage`; an account without `adventure.read` is denied (403); an unknown Adventure returns 404.
- `AdminSessionAdminIntegrationTest` (PostgreSQL Testcontainers) passes 3/3: an operator lists an account's sessions with no token-hash fields present, revokes one specific session (status becomes REVOKED with an `ACCOUNT_SESSION_REVOKED` audit row carrying the sessionId), a session belonging to another account (or an unknown id) returns 404, and an account without `account.support.manage` is denied (403).
- `AdminAccessCatalogIntegrationTest` (PostgreSQL Testcontainers) passes 2/2: an operator reads roles ADMIN/TESTER/USER, the ADMIN role's permission codes include access.role.assign/account.read/account.support.manage/adventure.read/audit.read with a live assignment count, the permission catalog contains those codes and is a superset of every role's grants, and an account without `access.role.assign` is denied (403). The Access UI is wired (`访问控制` page + `useAccessCatalogQuery`); admin `npm run build` (tsc+vite) green and `FlywaySchemaTest` 4/4 after V26 (ClientMenu->Permission referential integrity holds for `access.role.assign`).
- Scope note: this slice delivers the Player Support account-lifecycle and Authentication Session backend commands with their authorization and audit, plus disable/restore, a read-only Generation Attempt diagnostics panel, and a per-session list/revoke panel wired into the Accounts and Adventures web pages (admin `npm run build` tsc+vite green, `vitest` 6/6 green, backend session/audit/support/controller/OpenApiContract suites green). The remaining Issue 16 scope - dedicated Player Support and Access/Features Admin workspaces (Account/Session/Adventure/Attempt/Character routes; active-Attempt cancel; Role/Permission/Role-Template/Client-Menu editors; Feature management; drawer/card responsive shell) - is not yet implemented and remains open. Browser E2E across the four viewports is an honest follow-up (no Playwright suite exists for `apps/admin`). No acceptance box is ticked because each is a compound backend+UI requirement not yet fully met.

## Acceptance criteria

- [ ] Player Support distinguishes Account, Authentication Session, Adventure, Generation Attempt, and Character in routes and labels.
- [ ] Authorized staff can disable/restore Accounts, revoke sessions, inspect Adventure/Turn/Attempt/quota/version facts, and cancel an active Attempt through domain commands.
- [ ] Admin cannot view/set passwords, issue user tokens, impersonate a Player, edit Adventure state, or execute arbitrary data changes.
- [ ] Access administrators can create/edit Roles, assign fixed Permissions, start from Role Templates, and configure Menu Grants per Client Application.
- [ ] Multiple Roles union effective access; menu visibility never substitutes for Java Permission enforcement.
- [ ] Feature management changes product availability without granting Permission or Quota.
- [ ] Permission catalog, templates, menus, API enforcement, route/action states, and 401/403 tests update in the same slice.
- [ ] Responsive Admin uses drawer navigation and usable table/card transformations at phone, tablet, and desktop sizes.
- [ ] Every sensitive command records actor, reason, target, traceId, and result for Audit consumption.

## Blocked by

- [Issue 02](02-v1-account-auth-and-access.md)
- [Issue 09](09-responsive-adventure-query-state.md)
- [Issue 11](11-move-player-web-to-apps-web.md)

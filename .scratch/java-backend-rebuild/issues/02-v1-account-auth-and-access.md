Status: ready-for-agent
Implementation: complete
Milestone: M1
User stories: US-01, US-02, US-03, US-04, US-05, US-06, US-07, US-10, US-53

# Serve v1 Account auth and access through generated clients

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Correct the existing Java identity foundation into the canonical `/api/v1` Account contract and consume it from Player Web and Admin through the generated client. Make Role Assignments the sole authorization source, split production Reference Data from local fixtures and first-admin bootstrap, and complete memory access-token plus rotating HttpOnly refresh-cookie behavior.

## Acceptance criteria

- [x] Register, login, refresh, logout, Account profile, and current-capability operations are exposed under the v1 product API with stable error codes and traceId.
- [x] Player Web and Admin authenticate through the generated client and keep access tokens only in memory while refresh rotation uses an HttpOnly cookie.
- [x] RoleDefinition, UserRoleAssignment, and RolePermission are the only Role-based authorization source; legacy single-role values no longer grant access.
- [x] Multiple Role assignments union Permissions without negative Permission precedence.
- [x] Production Flyway creates only schema and Reference Data, never default Accounts or demo business records.
- [x] Local/test fixtures create disposable Accounts separately, and a one-time first-admin bootstrap cannot overwrite an existing administrator.
- [x] Pending Accounts cannot create Adventures or consume generation; the local/test verification bypass is unavailable in production-like profiles.
- [x] Permission, Role Template, Client Menu, frontend route/action guards, and 401/403 tests ship with the slice.
- [x] PostgreSQL integration and responsive login flows pass on desktop and phone viewports.

## Blocked by

- [Issue 01](01-postgresql-first-verification-harness.md)

## Comments

Resolved on 2026-07-16.

- Java exposes the canonical `/api/v1/account/me`, auth, and Admin Account/Adventure observation contracts, with Sa-Token login, Permission policies, stable error envelopes, `traceId`, and generated OpenAPI clients.
- Rotating refresh tokens use an HttpOnly `SameSite=Lax` cookie with trusted-Origin checks; Player Web and Admin keep access tokens only in independent in-memory stores.
- Role Assignments are the only role-based authorization source. Real HTTP tests prove legacy `User.role` cannot grant access, multiple Roles union Permissions, and revocation takes effect without issuing a new access token.
- Production migrations contain only schema and Reference Data. Local fixtures, first-admin bootstrap, Pending Account verification, one-use hashed tokens, and production-like bypass rejection are separate explicit paths.
- Review hardening added enumeration-resistant and rate-limited registration, Active Account status enforcement after Role resolution, atomic refresh rotation, refresh-cookie logout after access expiry, production `Secure` cookie fail-closed validation, and removal of destructive Adventure deletion.
- The final review pass made Role changes and their `AuditLog` facts transactional, revokes both presented Authentication Sessions on logout, restricts verification bypass and fixtures positively to `local`/`test`, and requires every catalog Permission to protect a real Java endpoint.
- Player and Admin Account/capability server state now uses TanStack Query. Role mutations invalidate Account queries, authentication changes clear the appropriate cache, and Player Menu Grants project into a responsive Adventure/Account navigation surface without becoming authorization.
- Sa-Token owns access-token login state and invalidation while the durable Authentication Session remains the persistence/audit adapter. The default and production maximum access-token lifetime are 15 minutes, and Sa-Token never writes the access token as a browser cookie.
- `mvn test`: 39 tests passed, including empty-schema Flyway, OpenAPI/access metadata, concurrent refresh reuse, dual-session logout, Sa-Token invalidation, production TTL validation, audited Role changes, and real Spring Boot HTTP on PostgreSQL 16 Testcontainers.
- `npm run openapi:check`, `npm run build`, `cd apps/admin && npm test` (4 tests), and `cd apps/admin && npm run build` passed.
- Browser checks passed at phone and desktop viewports with no horizontal overflow or incoherent overlap; the 390x844 pass also verified Menu Grant navigation and the Account view, and moved narrow-screen controls after screenshots exposed top-layer collisions.

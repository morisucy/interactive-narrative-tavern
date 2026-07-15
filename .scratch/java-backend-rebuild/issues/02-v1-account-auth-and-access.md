Status: ready-for-agent
Milestone: M1
User stories: US-01, US-02, US-03, US-04, US-05, US-06, US-07, US-10, US-53

# Serve v1 Account auth and access through generated clients

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Correct the existing Java identity foundation into the canonical `/api/v1` Account contract and consume it from Player Web and Admin through the generated client. Make Role Assignments the sole authorization source, split production Reference Data from local fixtures and first-admin bootstrap, and complete memory access-token plus rotating HttpOnly refresh-cookie behavior.

## Acceptance criteria

- [ ] Register, login, refresh, logout, Account profile, and current-capability operations are exposed under the v1 product API with stable error codes and traceId.
- [ ] Player Web and Admin authenticate through the generated client and keep access tokens only in memory while refresh rotation uses an HttpOnly cookie.
- [ ] RoleDefinition, UserRoleAssignment, and RolePermission are the only Role-based authorization source; legacy single-role values no longer grant access.
- [ ] Multiple Role assignments union Permissions without negative Permission precedence.
- [ ] Production Flyway creates only schema and Reference Data, never default Accounts or demo business records.
- [ ] Local/test fixtures create disposable Accounts separately, and a one-time first-admin bootstrap cannot overwrite an existing administrator.
- [ ] Pending Accounts cannot create Adventures or consume generation; the local/test verification bypass is unavailable in production-like profiles.
- [ ] Permission, Role Template, Client Menu, frontend route/action guards, and 401/403 tests ship with the slice.
- [ ] PostgreSQL integration and responsive login flows pass on desktop and phone viewports.

## Blocked by

- [Issue 01](01-postgresql-first-verification-harness.md)

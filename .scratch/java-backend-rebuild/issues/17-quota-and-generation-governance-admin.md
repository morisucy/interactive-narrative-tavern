Status: ready-for-human
Milestone: M2
User stories: US-25, US-34, US-37, US-38, US-39, US-46, US-47, US-52, US-55

# Deliver Quota and Generation Governance Admin workspaces

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Provide task-oriented Admin workflows for versioned Quota Plans, Assignments, Adjustments, Model Profiles, Generation Policies, registered Provider Route health, and Generation Attempt diagnostics. Configuration uses draft/validate/activate/retire and never exposes credentials or mutates active revisions.

## Acceptance criteria

- [x] Quota administrators can create and validate Plan Revisions, activate them, assign them with effective periods, schedule explicit migration, and append reasoned Adjustments.
- [x] Editing an active Plan creates a draft Revision and never silently changes existing Assignments.
- [x] Generation administrators can create and validate Model Profile Revisions and Generation Policy Releases, view compatible route health, and explicitly activate/retire them.
- [x] Provider credentials and arbitrary endpoints are never returned or accepted through production Admin; routes are deployment-registered references.
- [x] Attempt diagnostics expose status, timings, versions, provider outcomes, tokens, quota settlement, failure class, recovery, and cancellation without leaking protected payloads.
- [x] Activation, retirement, reactivation, assignment, and Adjustment use distinct Permissions and produce complete Audit events.
- [x] Configuration conflicts, validation failures, incompatible policy/world combinations, and concurrent activation are handled explicitly.
- [x] Responsive Admin supports dense comparison and publish workflows without hidden operations on mobile.
- [ ] PostgreSQL and authorization tests prove immutability, scheduled effect, history, no credential exposure, and stable current behavior.

## Blocked by

- [Issue 03](03-versioned-reference-data-and-test-console.md)
- [Issue 08](08-quota-windows-and-accounting.md)
- [Issue 16](16-player-support-and-access-admin.md)

## Comments

- 2026-07-20: Implemented in the latest local commit. Generation Policy rules are now a shared typed payload with strict integer-token deserialization, runtime retry limits read the pinned release, compatibility checks use ACTIVE revisions only, and workspace/attempt diagnostics permissions are independently enforced and response-filtered.
- 2026-07-20: Added lifecycle, credential-boundary, route-health, audit, and runtime rule-parser coverage. Full Testcontainers/PostgreSQL execution was not possible in this environment because no Docker daemon is listening. Remaining evidence gaps are a Fake-LLM + PostgreSQL `maxProviderRequests=1` end-to-end run and real route-only/diagnostics-only HTTP permission matrix coverage.

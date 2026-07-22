Status: ready-for-human
Implementation: complete
Milestone: M1
User stories: US-03, US-25, US-27, US-33, US-37, US-49, US-50, US-51, US-52

# Load versioned Reference Data and the core Test Console

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Provide the smallest versioned product configuration needed for the first Adventure: one official Git-authored World Revision, Model Profile Revisions, a compatible Generation Policy Release, initial Quota Plan Revision, and their validation/activation paths. Deliver the gated core Test Console with deterministic Fake LLM, loopback Ollama/LM Studio, temporary online provider, email bypass, controlled Clock, named fixtures, and generation failure scenarios.

## Acceptance criteria

- [x] At least one official World manifest imports idempotently into a stable World and immutable playable Revision.
- [x] Active Model Profile Revision, Generation Policy Release, and Quota Plan Revision can be resolved without exposing provider credentials to players.
- [x] Draft, Validated, Active, and Retired transitions are explicit; active revisions cannot be edited in place.
- [x] The Test Console exists only when both local/test profile and the explicit startup gate are active, and production-like startup fails when any bypass is enabled.
- [x] Fake LLM supports named deterministic success, malformed, empty, failure, timeout, and slow scenarios with scope and TTL.
- [x] Browser-direct LLM is restricted to allowlisted loopback Ollama/LM Studio.
- [x] A temporary public HTTPS provider is called by Java through an expiring test-only Model Profile; its key is memory-only, never returned or logged, and cleared on disable, expiry, or restart.
- [x] Core fixtures use application/domain flows rather than manual SQL and can reproduce a clean M1 scenario.
- [x] The initial Test Console is responsive and protected by dedicated test-console Permissions in addition to the environment gate.

## Blocked by

- [Issue 01](01-postgresql-first-verification-harness.md)
- [Issue 02](02-v1-account-auth-and-access.md)

## Comments

Resolved on 2026-07-17.

- Java imports and validates the Git-authored Emberfall World, resolves explicitly published Model Profile, Generation Policy, and Quota Plan revisions, and enforces immutable lifecycle transitions with step-up and audit.
- The local/test-only Test Console provides scoped expiring Fake LLM and failure scenarios, browser-direct loopback Ollama/LM Studio, an SSRF-hardened memory-only temporary online provider, controlled time, email bypass, and an application-flow M1 fixture command.
- Admin exposes versioned configuration separately from Test Console and can inspect complete revision content before activation. Player and Admin use the generated Java client without provider credentials.
- Browser acceptance passed at 390x844, 768x1024, and 1440x900 with no page-level overflow, overlap, blank content, or console errors.
- `mvn test`: 75 tests passed. Admin tests: 8 passed. Admin and Player production builds, API client typecheck, OpenAPI drift check, and final Standards/Spec reviews passed.

Status: ready-for-agent
Milestone: M1
User stories: US-03, US-25, US-27, US-33, US-37, US-49, US-50, US-51, US-52

# Load versioned Reference Data and the core Test Console

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Provide the smallest versioned product configuration needed for the first Adventure: one official Git-authored World Revision, Model Profile Revisions, a compatible Generation Policy Release, initial Quota Plan Revision, and their validation/activation paths. Deliver the gated core Test Console with deterministic Fake LLM, loopback Ollama/LM Studio, temporary online provider, email bypass, controlled Clock, named fixtures, and generation failure scenarios.

## Acceptance criteria

- [ ] At least one official World manifest imports idempotently into a stable World and immutable playable Revision.
- [ ] Active Model Profile Revision, Generation Policy Release, and Quota Plan Revision can be resolved without exposing provider credentials to players.
- [ ] Draft, Validated, Active, and Retired transitions are explicit; active revisions cannot be edited in place.
- [ ] The Test Console exists only when both local/test profile and the explicit startup gate are active, and production-like startup fails when any bypass is enabled.
- [ ] Fake LLM supports named deterministic success, malformed, empty, failure, timeout, and slow scenarios with scope and TTL.
- [ ] Browser-direct LLM is restricted to allowlisted loopback Ollama/LM Studio.
- [ ] A temporary public HTTPS provider is called by Java through an expiring test-only Model Profile; its key is memory-only, never returned or logged, and cleared on disable, expiry, or restart.
- [ ] Core fixtures use application/domain flows rather than manual SQL and can reproduce a clean M1 scenario.
- [ ] The initial Test Console is responsive and protected by dedicated test-console Permissions in addition to the environment gate.

## Blocked by

- [Issue 01](01-postgresql-first-verification-harness.md)
- [Issue 02](02-v1-account-auth-and-access.md)

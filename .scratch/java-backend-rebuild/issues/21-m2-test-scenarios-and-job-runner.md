Status: ready-for-agent
Milestone: M2
User stories: US-44, US-49, US-50, US-51, US-55

# Complete M2 Test Scenarios and Job Runner operations

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Expand the Test Console and persisted Job Runner for all M2 capabilities. Add predefined scenarios for streaming, World/upload, review, mail, MinIO, Redis, Jenkins, leases, crashes, and redelivery; expose safe diagnostics and controls without allowing arbitrary scripts, SQL, requests, or production activation.

## Acceptance criteria

- [ ] Test Scenario catalog covers SSE disconnect/late chunk, upload failure, World validation/review, mail failure, Redis/MinIO/Jenkins degradation, Job pause, lease expiry, crash boundaries, and duplicate delivery.
- [ ] Every scenario declares scope, TTL, expected capability effect, cleanup, and visible active status and resets automatically.
- [ ] Job Runner can be enabled/disabled by runtime role, claims PostgreSQL leases exclusively, renews or expires them safely, and exposes backlog/retry/dead-letter diagnostics.
- [ ] Mail provider failures are reduced to stable, sanitized transient, permanent, and delivery-indeterminate classifications; only eligible transient failures are retried automatically, while permanent failures dead-letter and indeterminate outcomes use provider idempotency or reconciliation before any redelivery.
- [ ] On startup and during polling, the Job Runner reclaims stranded verification deliveries left in `PENDING` after commit or process exit and dispatches them from a protected recoverable payload, or atomically replaces the expired/unrecoverable verification token before dispatch.
- [ ] Verification delivery handlers make terminal transitions idempotently: duplicate claims or redelivery cannot send or record more than one successful decision for the same delivery, and stale workers cannot overwrite a terminal state.
- [ ] Replaying any handler is idempotent and cannot duplicate Turn, Usage, mail decision, World Revision, review decision, or Audit event.
- [ ] Named fixtures create scenarios through domain services or disposable environment rebuild and never execute arbitrary SQL.
- [ ] Test Console cannot change Permission, ownership, quota facts, Adventure Rules, host time, deployment, or backup state.
- [ ] Production-like profile fails startup when any M2 Test Scenario or test-only adapter is enabled.
- [ ] Responsive diagnostics show active switches, remaining TTL, traceId, jobs, leases, capability state, and cleanup outcome.

## Blocked by

- [Issue 12](12-resumable-sse-generation.md)
- [Issue 13](13-private-custom-world-revisions.md)
- [Issue 17](17-quota-and-generation-governance-admin.md)

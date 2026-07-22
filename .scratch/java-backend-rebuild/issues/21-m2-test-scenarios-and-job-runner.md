Status: ready-for-agent
Milestone: M2
User stories: US-44, US-49, US-50, US-51, US-55

# Complete M2 Test Scenarios and Job Runner operations

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Expand the Test Console and persisted Job Runner for all M2 capabilities. Add predefined scenarios for streaming, World/upload, review, mail, MinIO, Redis, Jenkins, leases, crashes, and redelivery; expose safe diagnostics and controls without allowing arbitrary scripts, SQL, requests, or production activation.

## Implementation Notes

- Flyway V35 adds `failureClass` to `AccountMailDelivery` and persists three failure terminal states: `TRANSIENT / RETRYABLE_FAILED`, `PERMANENT / PERMANENT_FAILED`, and `INDETERMINATE / DELIVERY_INDETERMINATE`. Database constraints require each failure status to carry its matching `failureClass` and a non-empty stable-code-shaped `lastErrorCode`, while `PENDING` and `SENT` rows cannot carry failure metadata; the database does not enumerate the semantic class of every error code.
- The SMTP adapter recursively classifies Angus Mail, Spring Mail, SMTP response, connection, authentication, recipient, sender, TLS, socket, and unknown failure signals. It exposes only a fixed generic exception message, a failure class, and one of the stable sanitized codes `SMTP_CONNECTIVITY_FAILURE`, `SMTP_TRANSIENT_REJECTION`, `SMTP_AUTHENTICATION_FAILED`, `SMTP_RECIPIENT_REJECTED`, `SMTP_SENDER_REJECTED`, `SMTP_PERMANENT_REJECTION`, `SMTP_TLS_CONFIGURATION_FAILED`, or `SMTP_DELIVERY_INDETERMINATE`; provider messages and causes are not retained by the public failure.
- The local/test-only Test Console includes `MAIL_TRANSIENT_FAILURE`, `MAIL_PERMANENT_FAILURE`, and `MAIL_INDETERMINATE`. They accept only `account:<id>` or `global`, exact Account scope wins over the global fallback, the selected activation is consumed once, and unused activations expire at their TTL. Injected failures update mail capability health to degraded; when the Test Console is unavailable or no scenario matches, delivery delegates to the configured mail adapter.
- Mail delivery terminal transitions are compare-and-set from `PENDING`. Replaying the same terminal decision is idempotent; a different terminal decision, class, or error code is rejected instead of overwriting the recorded outcome.
- This slice does not implement automatic retries, a dead-letter runner, provider reconciliation, or recovery of deliveries stranded in `PENDING`. The composite acceptance criteria that require those capabilities therefore remain open.

## Verification Notes

- `SmtpAccountMailDeliveryTest` passes 15/15 and `UnavailableAccountMailDeliveryTest` passes 1/1, for a focused SMTP classification total of 16/16.
- `ScenarioAccountMailDeliveryTest` passes 4/4 and `TestScenarioRegistryTest` passes 7/7, for a focused mail Test Scenario total of 11/11.
- The complete V35 Java verification passes 319/319, including PostgreSQL 16 Testcontainers integration, V1-V35 migration and `OpenApiContractTest` 2/2. The focused mail/configuration group passes 37/37.
- The generated TypeScript client type-checks, the Admin production build passes, focused Admin tests pass 19/19, the access drift gate passes 10/10 across 12 surfaces, 13 menus, 79 frontend APIs, and 83 Java APIs, and P0 unit gates pass 33/33.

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

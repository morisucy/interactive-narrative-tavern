Status: ready-for-agent
Milestone: M2
User stories: US-02, US-06, US-08, US-09, US-41, US-47

# Deliver Account mail and support workflows

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Complete production-shaped verification, password reset, mail delivery, lockout diagnostics, and bounded support commands without adding impersonation or direct password setting. Mail remains an optional capability whose outage does not make core read APIs globally unavailable.

## Implementation Notes

- Account verification and password reset share the purpose-explicit Mail Delivery contract from ADR 0071, but their tokens are not interchangeable and each purpose owns its state transition. Password reset revokes every Authentication Session atomically with the password change; it may clear only a credential-failure lock and never changes verification, administrative disablement, ban, or deletion status.
- Registration now commits the Pending Account, hashed single-use verification token, and Verification Delivery (`AccountMailDelivery`) record before asynchronously invoking the mail adapter. Delivery success or classified failure is persisted in a separate transaction, so adapter latency cannot disclose whether an Account was newly created and an outage cannot roll back the Account.
- Public password-reset request and confirmation are implemented through the same purpose-explicit adapter. Requests return the same accepted payload for known and unknown addresses, persist only a token hash, and dispatch after commit. Confirmation consumes the token, replaces the password, and revokes every active Authentication Session in one transaction. Login and reset share an Account row lock so an old-password login cannot create a Session after the reset revocation boundary.
- Player Web exposes the enumeration-resistant password-reset request from the login view and handles confirmation at `/reset-password`. The mail link token is accepted only from the URL fragment, captured before React mounts, and removed from browser history immediately. Successful and terminal-invalid confirmations clear the captured token from module and App memory; successful confirmation also clears Account-bound Query state, persisted game state, and local authentication state before returning to login.
- Login, registration, and password-recovery modes clear credential fields and stale mutation errors when their semantics change. Mode switches are disabled while an operation is pending, request outcomes are announced to assistive technology, and terminal-invalid reset links provide an explicit return path. Authentication restoration intentionally disabled for a mail-link route is treated as ready-without-session, so returning to `/` cannot remain stuck in the restoration state.
- Password-reset request throttling and request dispatch are currently in-process, single-instance guards. A queue rejection or process exit before the processor commits can return the enumeration-resistant accepted response without creating a token or Delivery; an exit after commit leaves an inspectable `PENDING` Delivery. This is adequate for the supported local stack, but it is not a production multi-instance or durable-acceptance claim: shared atomic throttling, durable request acceptance, crash recovery, and automatic delivery retries belong with Issue 21's persistent Job Runner/runtime coordination.
- Support users with `account.support.manage` can inspect verification deliveries and request an audited resend. Resend is limited to Pending Accounts, enforces a configurable cooldown, invalidates prior unused tokens, and follows the same token-then-Account lock order as verification.
- A Pending Account can authenticate with its own credentials and request an audited verification resend through `POST /api/v1/auth/email-verification-resends`. The endpoint accepts no email or Account id, derives the target only from the current access token, reuses the same database cooldown and token lock order as support resend, and is surfaced on the Player Pending Account status view.
- Account mail now has an optional SMTP adapter configured through `INTAVERN_MAIL_*`. Mail is disabled by default; the disabled adapter reports `DEGRADED / NOT_CONFIGURED` and delivery attempts return `PERMANENT / MAIL_NOT_CONFIGURED`, while an enabled but unused adapter starts at `UNKNOWN / NOT_OBSERVED` and records only sanitized success/failure observations. Production-like profiles require an HTTPS frontend root origin and SMTP STARTTLS. Provider exceptions are recursively reduced to a sanitized class and stable error code without exposing provider messages or causes. Transient, permanent, and delivery-indeterminate failures persist as `RETRYABLE_FAILED`, `PERMANENT_FAILED`, and `DELIVERY_INDETERMINATE` respectively. This classification does not claim automatic retry, dead-letter, or provider reconciliation support; those remain in Issue 21.
- `/api/health` is process-only liveness. `/api/ready` returns `503 NOT_READY` only when PostgreSQL is unavailable and includes typed PostgreSQL, Redis, MinIO, and mail capability snapshots; optional capability degradation never changes global readiness. Redis and MinIO remain explicitly `UNKNOWN / NOT_OBSERVED` until their independent capability probes are implemented.
- The local Docker stack can opt into Mailpit with `ENABLE_MAILPIT=true`; it captures registration-verification and password-reset messages on loopback and is not present in the production Compose file. Mailpit remains a startup/configuration-owned local mail sink rather than a Test Console fixture. A process exit between commit and provider dispatch still leaves an inspectable `PENDING` delivery. Automatic recovery and retries require Issue 21's persistent Job Runner and a recoverable protected delivery payload. Password-reset admin trigger/list workflows and lockout diagnostics remain unimplemented.
- The local/test-only Admin Test Console now provides `MAIL_TRANSIENT_FAILURE`, `MAIL_PERMANENT_FAILURE`, and `MAIL_INDETERMINATE`. Each scenario accepts either `account:<id>` or `global`; an exact Account activation takes precedence over the global fallback, the matched activation is consumed after one delivery attempt, and unused activations expire at their TTL. Both the local/test profile and the Test Console enablement gate must be active, so these scenarios are unavailable in production-like profiles.

## Verification Notes

- The current focused SMTP adapter verification passes 16/16: `SmtpAccountMailDeliveryTest` passes 15/15 and `UnavailableAccountMailDeliveryTest` passes 1/1. It covers sanitized transient, permanent, and indeterminate classification plus the disabled adapter's stable not-configured result.
- The current mail Test Scenario verification passes 11/11: `ScenarioAccountMailDeliveryTest` passes 4/4 and `TestScenarioRegistryTest` passes 7/7. It covers all three classifications, exact-Account precedence over global, one-shot consumption, TTL expiry, capability-health degradation, and delegation when no matching scenario is active.
- The complete V35 Java verification passes 319/319, including PostgreSQL 16 Testcontainers integration, V1-V35 migration and `OpenApiContractTest` 2/2. The focused mail/configuration group passes 37/37, including terminal-state idempotency and the TLS certificate-cause regression.
- The generated TypeScript client type-checks, the Admin production build passes, and focused Admin tests pass 19/19. The access drift gate passes 10/10 across 12 surfaces, 13 menus, 79 frontend APIs, and 83 Java APIs, including a fail-closed check that an all-Permissions route cannot silently weaken to any-Permission. P0 unit gates pass 33/33.
- Local and production Compose configurations render successfully. The Mailpit profile and SMTP environment rendering are covered by 6/6 deployment-script tests, including IPv4-loopback-only port publication, enabled-to-disabled convergence, valid Compose profile argument ordering, and shell-safe preservation of names and credentials containing spaces or metacharacters. Pulling and exercising the Mailpit image against a live SMTP exchange remains an operational verification step, not an automated-test claim.
- Player Web tests pass 23/23, including fragment removal, terminal-invalid reset classification, Account-query cleanup, and the disabled-restoration readiness regression. The Player production build passes; its existing `authClient.ts` mixed dynamic/static import and main-bundle size warnings remain non-blocking.

## Acceptance criteria

- [x] Registration creates a Pending Account and sends a single-use expiring verification flow through the mail adapter.
- [x] Verification activates the Account idempotently; generation remains unavailable until verified outside guarded local/test bypass.
- [x] Password reset uses single-use expiring tokens, revokes every Authentication Session, and never reveals or directly stores a raw password outside the request.
- [ ] Support staff can resend verification/reset delivery, inspect lockout and delivery status, disable/restore Accounts, and revoke sessions through explicit Permissions.
- [x] Support cannot force production verification, view/set a password, issue an access token, or impersonate the Account.
- [x] Mail outage reports capability degradation and a classified delivery status while unrelated authenticated reads remain available.
- [ ] Reconcile and verify the separate mail test-tool gates: Mailpit through explicit local startup configuration, and delivery-failure scenarios only through the gated Test Console.
- [ ] Audit, rate limiting, anti-enumeration behavior, responsive Admin states, and PostgreSQL integration tests are complete.

## Blocked by

- [Issue 02](02-v1-account-auth-and-access.md)
- [Issue 16](16-player-support-and-access-admin.md)

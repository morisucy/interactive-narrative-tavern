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
- Registration now commits the Pending Account, hashed single-use verification token, and Verification Delivery (`AccountMailDelivery`) record before asynchronously invoking the mail adapter. Delivery success or retryable failure is persisted in a separate transaction, so adapter latency cannot disclose whether an Account was newly created and an outage cannot roll back the Account.
- Public password-reset request and confirmation are implemented through the same purpose-explicit adapter. Requests return the same accepted payload for known and unknown addresses, persist only a token hash, and dispatch after commit. Confirmation consumes the token, replaces the password, and revokes every active Authentication Session in one transaction. Login and reset share an Account row lock so an old-password login cannot create a Session after the reset revocation boundary.
- Player Web exposes the enumeration-resistant password-reset request from the login view and handles confirmation at `/reset-password`. The mail link token is accepted only from the URL fragment, captured before React mounts, and removed from browser history immediately. Successful and terminal-invalid confirmations clear the captured token from module and App memory; successful confirmation also clears Account-bound Query state, persisted game state, and local authentication state before returning to login.
- Login, registration, and password-recovery modes clear credential fields and stale mutation errors when their semantics change. Mode switches are disabled while an operation is pending, request outcomes are announced to assistive technology, and terminal-invalid reset links provide an explicit return path. Authentication restoration intentionally disabled for a mail-link route is treated as ready-without-session, so returning to `/` cannot remain stuck in the restoration state.
- Password-reset request throttling and request dispatch are currently in-process, single-instance guards. A queue rejection or process exit before the processor commits can return the enumeration-resistant accepted response without creating a token or Delivery; an exit after commit leaves an inspectable `PENDING` Delivery. This is adequate for the supported local stack, but it is not a production multi-instance or durable-acceptance claim: shared atomic throttling, durable request acceptance, crash recovery, and automatic delivery retries belong with Issue 21's persistent Job Runner/runtime coordination.
- Support users with `account.support.manage` can inspect verification deliveries and request an audited resend. Resend is limited to Pending Accounts, enforces a configurable cooldown, invalidates prior unused tokens, and follows the same token-then-Account lock order as verification.
- A Pending Account can authenticate with its own credentials and request an audited verification resend through `POST /api/v1/auth/email-verification-resends`. The endpoint accepts no email or Account id, derives the target only from the current access token, reuses the same database cooldown and token lock order as support resend, and is surfaced on the Player Pending Account status view.
- A process exit between commit and provider dispatch leaves an inspectable `PENDING` delivery that support can resend; automatic recovery requires Issue 21's persistent Job Runner and a recoverable protected delivery payload. No production mail provider, password-reset admin trigger/list workflow, lockout diagnostics, mail Test Scenario, or mail capability health projection is claimed by this slice.

## Verification Notes

- `AccountVerificationMailServiceTest` passes 5/5; the focused controller selection passes alongside it.
- `AccountAccessIntegrationTest` passes 15/15 and `AccountSupportAdminIntegrationTest` passes 6/6 on PostgreSQL 16 through Testcontainers. Owner resend coverage rejects missing authentication and Active Accounts, preserves one live verification token, enforces cooldown, and records same-Account audit ownership. V1-V34 migration and `OpenApiContractTest` pass 2/2; the generated TypeScript client and access drift gate are current.
- `PasswordResetIntegrationTest` passes 5/5 on PostgreSQL 16 through Testcontainers, covering anti-enumeration, hash-only token persistence, atomic password/session replacement, unchanged disabled Account status, one-time and concurrent token consumption, provider failure state, the old-password login race, delivery retention after token cleanup, and idempotent terminal delivery replay with conflicting outcomes rejected. V1-V34 migration is exercised by this test.
- The complete Java verification suite passes 255/255. `OpenApiContractTest` passes 2/2, the generated TypeScript client type-checks, and the frontend access drift gate passes 9/9.
- Player Web tests pass 23/23, including fragment removal, terminal-invalid reset classification, Account-query cleanup, and the disabled-restoration readiness regression. The Player production build passes; its existing `authClient.ts` mixed dynamic/static import and main-bundle size warnings remain non-blocking.

## Acceptance criteria

- [ ] Registration creates a Pending Account and sends a single-use expiring verification flow through the mail adapter.
- [ ] Verification activates the Account idempotently; generation remains unavailable until verified outside guarded local/test bypass.
- [x] Password reset uses single-use expiring tokens, revokes every Authentication Session, and never reveals or directly stores a raw password outside the request.
- [ ] Support staff can resend verification/reset delivery, inspect lockout and delivery status, disable/restore Accounts, and revoke sessions through explicit Permissions.
- [ ] Support cannot force production verification, view/set a password, issue an access token, or impersonate the Account.
- [ ] Mail outage reports capability degradation and retryable delivery status while unrelated authenticated reads remain available.
- [ ] Mail sink and delivery-failure Test Scenarios are available only through the gated Test Console.
- [ ] Audit, rate limiting, anti-enumeration behavior, responsive Admin states, and PostgreSQL integration tests are complete.

## Blocked by

- [Issue 02](02-v1-account-auth-and-access.md)
- [Issue 16](16-player-support-and-access-admin.md)

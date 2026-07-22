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
- Support users with `account.support.manage` can inspect verification deliveries and request an audited resend. Resend is limited to Pending Accounts, enforces a configurable cooldown, invalidates prior unused tokens, and follows the same token-then-Account lock order as verification.
- A process exit between commit and in-memory dispatch leaves an inspectable `PENDING` delivery that support can resend; automatic recovery requires Issue 21's persistent Job Runner and a recoverable protected delivery payload. No production mail provider, password-reset flow, lockout diagnostics, owner resend endpoint, mail Test Scenario, or mail capability health projection is claimed by this slice.

## Verification Notes

- `AccountVerificationMailServiceTest` passes 5/5; the focused controller selection passes alongside it.
- `AccountAccessIntegrationTest` passes 14/14 and `AccountSupportAdminIntegrationTest` passes 6/6 on PostgreSQL 16 through Testcontainers. V1-V33 migration and `OpenApiContractTest` pass 2/2; the generated TypeScript client and access drift gate are current.

## Acceptance criteria

- [ ] Registration creates a Pending Account and sends a single-use expiring verification flow through the mail adapter.
- [ ] Verification activates the Account idempotently; generation remains unavailable until verified outside guarded local/test bypass.
- [ ] Password reset uses single-use expiring tokens, revokes relevant Authentication Sessions, and never reveals or directly stores a raw password outside the request.
- [ ] Support staff can resend verification/reset delivery, inspect lockout and delivery status, disable/restore Accounts, and revoke sessions through explicit Permissions.
- [ ] Support cannot force production verification, view/set a password, issue an access token, or impersonate the Account.
- [ ] Mail outage reports capability degradation and retryable delivery status while unrelated authenticated reads remain available.
- [ ] Mail sink and delivery-failure Test Scenarios are available only through the gated Test Console.
- [ ] Audit, rate limiting, anti-enumeration behavior, responsive Admin states, and PostgreSQL integration tests are complete.

## Blocked by

- [Issue 02](02-v1-account-auth-and-access.md)
- [Issue 16](16-player-support-and-access-admin.md)

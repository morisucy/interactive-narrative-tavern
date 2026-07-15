Status: ready-for-agent
Milestone: M2
User stories: US-02, US-06, US-08, US-09, US-41, US-47

# Deliver Account mail and support workflows

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Complete production-shaped verification, password reset, mail delivery, lockout diagnostics, and bounded support commands without adding impersonation or direct password setting. Mail remains an optional capability whose outage does not make core read APIs globally unavailable.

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

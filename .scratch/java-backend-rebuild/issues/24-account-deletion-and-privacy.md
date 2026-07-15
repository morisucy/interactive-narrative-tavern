Status: ready-for-agent
Milestone: M3
User stories: US-06, US-08, US-09, US-41, US-47, US-61

# Implement Account deletion, recovery, export, and anonymization

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Deliver the complete Account privacy lifecycle. A deletion request immediately revokes access and enters a 30-day recoverable state; verified recovery restores the Account within the window; expiry runs an idempotent job that erases or anonymizes data according to ownership and retention rules. Provide a user export without exposing other Accounts or internal secrets.

## Acceptance criteria

- [ ] An Account owner can request deletion after recent authentication, immediately revoking all Authentication Sessions and blocking login/generation.
- [ ] The Account remains Deletion-Pending for 30 days with an explicit deadline and cannot be confused with disabled or banned status.
- [ ] Verified owner recovery within the window restores access through a bounded, audited flow without administrator impersonation.
- [ ] Expiry invokes an idempotent background process that erases credentials/personal identifiers and anonymizes retained shared/audit facts according to documented rules.
- [ ] Adventure, Turn, World, upload, Usage, Audit, and operational retention decisions are explicit and preserve referential integrity without fabricated relationships.
- [ ] Data export is authenticated, scoped, asynchronous where necessary, expiring, and delivered without raw secrets or unrelated data.
- [ ] Admin support can inspect status and perform only approved recovery/completion commands with dedicated Permission, MFA step-up, reason, and Audit.
- [ ] Controlled-Clock tests cover request, immediate revoke, repeated request, recovery, expiry, job retry, export, and anonymization.

## Blocked by

- [Issue 20](20-account-mail-and-support-workflows.md)
- [Issue 23](23-production-security-and-step-up.md)

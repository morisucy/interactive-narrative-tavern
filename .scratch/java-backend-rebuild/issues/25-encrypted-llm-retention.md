Status: ready-for-agent
Milestone: M3
User stories: US-43, US-46, US-47, US-62

# Encrypt and expire raw LLM payloads

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Protect sensitive raw prompts and provider responses independently of committed Turn content. Encrypt raw payloads with rotatable deployment-managed keys, expose only redacted operational summaries by default, require elevated audited access for justified inspection, and delete raw material automatically after 30 days.

## Acceptance criteria

- [ ] Raw prompt, raw response, provider error body, and other designated sensitive generation payloads are encrypted before durable storage.
- [ ] Encryption keys are referenced through production secret management, support rotation, and never appear in database rows, APIs, Admin, metrics, or logs.
- [ ] Normal Attempt/Turn/Admin queries return redacted summaries and metadata rather than raw payloads.
- [ ] Raw inspection requires a dedicated Permission, recent MFA step-up, reason, narrow target, and complete Audit event.
- [ ] A persisted idempotent retention job deletes raw payloads after 30 days and reports backlog/failure without deleting committed Turn narrative.
- [ ] Backup and restore handling preserves encryption and retention expectations without making expired raw data newly available.
- [ ] Tests cover encryption at rest, redaction, authorization, key rotation, expiry boundary, job retry, missing key fail-closed behavior, and Audit.

## Blocked by

- [Issue 22](22-retire-nestjs-and-browser-cloud-providers.md)
- [Issue 23](23-production-security-and-step-up.md)

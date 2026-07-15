Status: ready-for-agent
Milestone: M3
User stories: US-44, US-57, US-59

# Meet PostgreSQL and MinIO backup and restore objectives

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Implement and prove the accepted recovery objectives for the future production deployment. PostgreSQL needs continuous WAL-based recovery around regular base backups; MinIO needs versioning and independent incremental copies; encrypted backups must live off-host with documented retention and isolated restore exercises.

## Acceptance criteria

- [ ] PostgreSQL base backup and continuous WAL archive can restore to a selected point with an observed RPO no greater than 15 minutes.
- [ ] MinIO versioning and off-host incremental backup restore object content and metadata consistently with PostgreSQL references.
- [ ] Backup copies are encrypted off-host and retained for seven daily, four weekly, and twelve monthly recovery points.
- [ ] Automated checks verify backup completion, age, size, integrity indicators, key availability, and restore prerequisites without exposing secrets.
- [ ] An isolated restore rebuilds a coherent Java environment, validates Flyway/schema, durable counts, sampled content, object references, and authentication-session policy.
- [ ] The measured end-to-end restore completes within the two-hour RTO or reports a blocking readiness failure.
- [ ] Destructive migrations and production cutovers require a verified recovery point.
- [ ] Admin exposes backup health summaries and links only; restore remains an operational runbook/Jenkins action.
- [ ] Monthly automated checks and quarterly restore-exercise scheduling are documented and testable.

## Blocked by

- [Issue 22](22-retire-nestjs-and-browser-cloud-providers.md)

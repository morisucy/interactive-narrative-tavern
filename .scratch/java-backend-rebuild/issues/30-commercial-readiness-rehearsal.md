Status: ready-for-agent
Milestone: M3
User stories: US-47, US-56, US-57, US-58, US-59, US-60, US-61, US-62, US-63

# Rehearse and sign off commercial readiness

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Run the final production-equivalent rehearsal and produce a signed readiness report. Starting from a clean single host and protected secrets, deploy the complete system, exercise Player/Admin workflows, trigger and recover representative failures, verify alerts and privacy jobs, create and restore backups, and prove all M3 gates without requiring public traffic.

## Acceptance criteria

- [ ] A clean environment deploys immutable Java, Player Web, Admin, PostgreSQL, Redis, MinIO, Jenkins integration, and monitoring through documented automation.
- [ ] Complete Player and Admin acceptance journeys pass with production-like Test Console and bypasses disabled.
- [ ] MFA/step-up, Account deletion/recovery/anonymization, raw payload expiry, Permission/menu mapping, and Audit are verified end to end.
- [ ] Representative provider, Redis, MinIO, mail, Job Runner, Jenkins status, and application failures trigger expected degradation, alerts, runbooks, and recovery.
- [ ] Backup and isolated restore demonstrate measured RPO no greater than 15 minutes and RTO no greater than two hours.
- [ ] Deployment failure-stop, resume, schema-compatible Java rollback, and explicit restore paths are rehearsed with reports.
- [ ] No active NestJS, Prisma runtime, production test bypass, browser cloud credential, Admin infrastructure control, or unreviewed manual data repair remains.
- [ ] A final report records versions, configs, tests, metrics, risks, accepted residuals, runbook links, evidence, and the explicit conclusion that public launch remains a separate decision.

## Blocked by

- [Issue 29](29-nonfunctional-readiness.md)

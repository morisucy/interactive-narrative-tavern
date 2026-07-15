Status: ready-for-agent
Milestone: M3
User stories: US-47, US-48, US-56, US-57, US-58, US-59

# Productionize Jenkins deployment and maintenance automation

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Promote the M1 local cutover workflow into production-equivalent Jenkins pipelines for a single-host Docker Compose deployment. Jenkins owns build, test, deploy, schema migration, maintenance, rollback to a schema-compatible Java artifact or explicit restore, smoke, and signed status reporting; Admin remains observation and navigation only.

## Acceptance criteria

- [ ] Jenkins runs immutable artifact build, Java/PostgreSQL tests, generated-client drift, Player/Admin builds, security checks, and image publication before deployment.
- [ ] Deployment uses maintenance lock, active-Attempt drain policy, verified recovery point, Flyway/backfill, data validation, Java/Web/Admin start, smoke, and report checkpoints.
- [ ] Resume and failure-stop behavior is deterministic and never starts NestJS or runs automatic down migrations.
- [ ] Rollback choices are limited to a schema-compatible Java artifact, forward fix, or explicit rehearsed restore with clear operator confirmation.
- [ ] Jenkins credentials and deployment secrets remain outside Admin and logs and follow rotation policy.
- [ ] Signed, replay-resistant status events update the Admin projection with version, environment, stage, result, duration, and allowlisted Jenkins link.
- [ ] A fully automated local stop command and maintenance workflow remain available for the current personal Docker environment.
- [ ] Runbooks and tests cover success, build failure, migration failure, smoke failure, resume, compatible Java rollback, and restore escalation.

## Blocked by

- [Issue 19](19-jenkins-status-and-ops-links.md)
- [Issue 22](22-retire-nestjs-and-browser-cloud-providers.md)

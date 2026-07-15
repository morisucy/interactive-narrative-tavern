Status: ready-for-agent
Milestone: M2
User stories: US-20, US-44, US-53, US-56, US-57

# Retire NestJS runtime, Prisma runtime, and browser cloud providers

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Close M2 with a parity audit and contraction. Map every retained Nest behavior to a passing Java test or an explicit rejection, then remove Nest runtime code, Prisma runtime and migration commands, dual-response handling, browser cloud-provider configuration, obsolete seed/sample data, and documentation that presents the old system as active.

## Acceptance criteria

- [ ] A documented parity matrix accounts for every Nest controller/service behavior as retained in Java, intentionally redesigned, or rejected.
- [ ] Full Player and Admin E2E proves all retained M2 capabilities through Java and the generated client.
- [ ] Active source, scripts, CI, Compose, Docker images, package commands, environment rendering, and setup docs have no Nest runtime or Prisma runtime dependency.
- [ ] Browser cloud provider endpoints, API keys, prompt assembly, authoritative Event/Ending logic, and dual Java/Nest response branches are removed.
- [ ] Development fixtures, production Reference Data, and Admin bootstrap remain separate and no production migration creates demo Accounts or Ops truth.
- [ ] Legacy physical tables remain only where an accepted expand-contract migration still requires them; no API compatibility alias is retained for Nest routes.
- [ ] Removal preserves durable data and a clean Java-only build/cutover/recovery path.
- [ ] Search-based guards and CI prevent reintroduction of active Nest/Prisma/browser-cloud references.
- [ ] The repository documentation names Java as the only backend runtime and marks remaining historical materials clearly.

## Blocked by

- [Issue 12](12-resumable-sse-generation.md)
- [Issue 14](14-world-review-publication-and-safety.md)
- [Issue 15](15-new-game-plus-legacy.md)
- [Issue 17](17-quota-and-generation-governance-admin.md)
- [Issue 18](18-content-governance-and-audit-admin.md)
- [Issue 19](19-jenkins-status-and-ops-links.md)
- [Issue 20](20-account-mail-and-support-workflows.md)
- [Issue 21](21-m2-test-scenarios-and-job-runner.md)

Status: ready-for-agent
Milestone: M2
User stories: US-47, US-48, US-55, US-58

# Project Jenkins status and external Ops links

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Replace Admin pipeline, release, and deployment controls with an Operations workspace that observes signed Jenkins status projections and capability summaries, then links authorized operators to allowlisted specialized consoles. Jenkins remains the only deployment and rollback authority.

## Acceptance criteria

- [ ] Java accepts authenticated, replay-resistant, signed Jenkins status events and stores a read-only projection with source timestamps and stale-state handling.
- [ ] Admin shows pipeline/deployment status, last success/failure, environment, version, duration, and link without any run/deploy/rollback endpoint.
- [ ] Jenkins, Grafana, Alertmanager, Loki, pgAdmin, and MinIO destinations come from deployment allowlists and cannot be arbitrary user URLs.
- [ ] Each link and summary is protected by the appropriate read Permission and Client Menu Grant.
- [ ] Stale, invalid signature, replayed, out-of-order, and unavailable source states are explicit and audited.
- [ ] External navigation is responsive and accessible from mobile without embedding privileged third-party consoles.
- [ ] Existing placeholder/sample Ops records no longer masquerade as operational truth.
- [ ] Contract and security tests prove that Admin cannot trigger service operations and only Jenkins can update deployment truth.

## Blocked by

- [Issue 10](10-automated-java-runtime-cutover.md)
- [Issue 16](16-player-support-and-access-admin.md)

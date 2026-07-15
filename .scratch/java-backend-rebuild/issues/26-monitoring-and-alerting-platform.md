Status: ready-for-agent
Milestone: M3
User stories: US-43, US-46, US-48, US-58

# Deploy the monitoring and alerting platform

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Turn the M1 observability signals into an operable single-host monitoring stack with Prometheus, Grafana, Alertmanager, and Loki. Provide actionable dashboards and alerts for API, PostgreSQL, generation, quota, Job Runner, optional dependencies, cutover/deployments, and backup freshness while keeping sensitive content out of labels and logs.

## Acceptance criteria

- [ ] Prometheus scrapes Java, PostgreSQL, host/container, and required component metrics with bounded-cardinality labels.
- [ ] Grafana dashboards cover API/error/latency, dependency capability state, Generation Attempts/provider outcomes, quota Reservations, Job leases, PostgreSQL pools, and deployment/backup status.
- [ ] Loki receives structured logs correlated by traceId and domain ids with documented redaction and retention.
- [ ] Alertmanager routes actionable alerts for readiness, sustained errors/latency, stuck Attempts/jobs, reservation leaks, database/storage pressure, provider outage, backup staleness, and invalid Jenkins projections.
- [ ] Every alert has severity, owner, threshold rationale, dashboard link, runbook link, and tested recovery signal.
- [ ] Admin Operations shows only read-only summaries and allowlisted links to the specialized platforms.
- [ ] Monitoring component failure does not make the product API globally unready.
- [ ] Synthetic failure tests prove alert fire, deduplication, silence/routing, resolution, and no sensitive-data leakage.

## Blocked by

- [Issue 22](22-retire-nestjs-and-browser-cloud-providers.md)

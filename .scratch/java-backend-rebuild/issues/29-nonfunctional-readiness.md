Status: ready-for-agent
Milestone: M3
User stories: US-40, US-51, US-54, US-55, US-58, US-60, US-63

# Prove load, degradation, security, and mobile readiness

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Execute the nonfunctional verification required before commercial readiness. Measure the single-host system under realistic player and Admin load, concurrent Generation Attempts, optional dependency failure, weak networks, mobile browsers, and adversarial security cases, then turn findings into fixed limits, alerts, runbooks, or explicit readiness blockers.

## Acceptance criteria

- [ ] A documented workload model covers login/refresh, Adventure reads, generation duration, SSE connections, provider fallback, Admin queries, jobs, and uploads.
- [ ] Load tests establish safe concurrency, queueing, database pool, memory/CPU, storage, token, and response-time limits for the single-host target.
- [ ] Concurrent command, Attempt, quota, lease, and activation tests prove no duplicate Turn, overspend, lost update, or configuration split-brain.
- [ ] Redis, MinIO, mail, provider, Job Runner, Jenkins projection, and monitoring failure each produce the accepted capability degradation without global outage.
- [ ] Security tests cover auth/session rotation, Permission/ownership, MFA/step-up, CSRF/origin, SSRF, upload validation, injection, secret/log leakage, rate limit, and replay.
- [ ] Player Web and Admin pass mobile Safari/Chrome, phone/tablet/desktop, portrait/landscape, safe area, virtual keyboard, touch, reduced motion, weak network, and performance checks.
- [ ] Observed failures link to alerts and runbooks and are resolved or recorded as M3 blockers with owners.
- [ ] Results state whether a separate Worker or multi-host design is justified; no split occurs without evidence.

## Blocked by

- [Issue 23](23-production-security-and-step-up.md)
- [Issue 24](24-account-deletion-and-privacy.md)
- [Issue 25](25-encrypted-llm-retention.md)
- [Issue 26](26-monitoring-and-alerting-platform.md)
- [Issue 27](27-backup-and-restore-objectives.md)
- [Issue 28](28-production-jenkins-deployment.md)

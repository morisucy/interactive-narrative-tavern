---
status: accepted
---

# Degrade optional capabilities instead of the whole API

PostgreSQL, successful Flyway migration, and valid core configuration are readiness dependencies; their failure makes the API unready. Redis, model providers, MinIO, email, and the Job Runner expose independent capability health and disable only caching/rate-limit acceleration, generation, upload/export, mail delivery, or background work respectively. Liveness reflects only process responsiveness, and optional dependency outages never trigger a global restart loop, requiring durable correctness to remain in PostgreSQL rather than Redis-only state.

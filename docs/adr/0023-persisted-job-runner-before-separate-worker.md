---
status: accepted
---

# Use a persisted Job Runner before a separate Worker service

The first Java runtime remains one modular-monolith build and, by default, one process containing both HTTP APIs and a persisted Job Runner. Asynchronous jobs are stored before execution, claimed with an exclusive database lease, and handled idempotently under at-least-once delivery; an environment switch can disable the runner or start the same build as a dedicated worker later. Synchronous Adventure generation continues through Generation Attempts and is not converted into a polling job workflow.

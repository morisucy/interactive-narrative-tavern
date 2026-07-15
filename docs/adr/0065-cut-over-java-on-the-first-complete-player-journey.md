---
status: accepted
---

# Cut over Java on the first complete player journey

M1 Java Runtime Cutover is gated by one complete Java-owned player journey: authentication with guarded local verification bypass, an official Git-authored World Revision, Model Profile selection, Draft and opening generation, Choice and FreeText intents with idempotency and optimistic concurrency, synchronous recoverable and explicitly cancellable Generation Attempts, server-owned rules including Events and Endings, durable snapshot and Turn history, resume, quota accounting, generated OpenAPI client use, and the required real-PostgreSQL, Fake-LLM E2E, drift, migration, cutover, and smoke checks. Passing M1 makes Java the default Compose API with no Nest rollback, but deliberately leaves SSE, custom World publication, New Game Plus, the complete Admin workspaces, the monitoring platform, billing, and Kubernetes outside the cutover gate.

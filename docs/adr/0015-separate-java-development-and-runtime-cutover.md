---
status: accepted
---

# Separate Java development and runtime cutover

Java becomes the backend development mainline immediately: new backend product work goes only into `apps/server-java`, while NestJS remains frozen as a behavioral reference and temporary pre-cutover runtime. Java becomes the default local, CI, and production runtime only after the first complete player journey passes on Java: login, adventure creation, server-owned generation, turn progression, save, and restore. Every LLM operation used by that journey must run synchronously through Java with quota reservation, settlement or release, and request logging; SSE streaming is an enhancement after runtime cutover, not a cutover gate. Runtime cutover, full backend capability parity, and public commercial readiness are separate acceptance milestones: selecting Java as the production artifact does not itself authorize public launch. Once runtime cutover occurs, NestJS is not an operational rollback target; recovery uses a compatible Java artifact, a rehearsed database restore, or a forward fix. This preserves a runnable regression baseline before cutover without creating two active backend product lines, then leaves NestJS only as a non-runtime behavioral reference.

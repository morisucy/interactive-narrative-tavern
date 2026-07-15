---
status: superseded by ADR-0015
---

# Immediate Java API cutover

ADR-0001 established Java as the target backend runtime while leaving NestJS as a temporary runnable backend during migration. We revised the cutover timing: the project should replace NestJS immediately as the active API runtime instead of waiting for Java to reach feature parity first.

This makes the next phase a cutover-first migration. The Java backend becomes the only runtime path to invest in, and missing business capabilities should be ported directly into `apps/server-java` rather than extended in `apps/api`. NestJS may remain in the repository only as a read-only reference until its behavior has been copied or intentionally discarded.

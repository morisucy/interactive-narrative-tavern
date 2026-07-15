---
status: accepted
---

# Use Java-only expand-then-contract migrations

After Java runtime cutover, database evolution does not preserve NestJS compatibility and NestJS is never an operational rollback target. Risky replacements still separate expansion and backfill from destructive contraction: Java first reads the new authoritative structures, production data and metrics are verified, and a later Flyway migration removes legacy columns or tables. Cutover recovery uses a rehearsed database restore, a schema-compatible Java artifact, or a forward fix rather than restarting NestJS or applying automatic down migrations.

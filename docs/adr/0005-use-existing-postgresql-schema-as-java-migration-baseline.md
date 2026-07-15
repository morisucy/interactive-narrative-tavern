# Use the existing PostgreSQL schema as the Java migration baseline

The current NestJS and Prisma implementation has already established a PostgreSQL schema for users, auth sessions, permissions, quotas, world templates, game sessions, turns, LLM request logs, uploads, audit logs, and ops-console records. We decided that the first Java backend migration must treat this existing schema as the compatibility baseline.

Java should first preserve the current table shape, seed data expectations, and API behavior before any schema cleanup, table renaming, or database engine migration. This keeps implementation migration separate from data-model redesign, making regressions easier to diagnose and allowing a later schema or MySQL migration to be planned as its own project.

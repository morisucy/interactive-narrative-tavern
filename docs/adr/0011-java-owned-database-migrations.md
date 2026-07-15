# Java-owned database migrations

The project is removing NestJS from the runtime surface, so database migration ownership should also move out of the NestJS and Prisma toolchain. We decided that the Java backend owns database migrations going forward.

The first Java migration set should be equivalent to the current PostgreSQL schema established by Prisma, preserving existing table shape and seed expectations while removing the need to run `apps/api` Prisma commands as part of the Java runtime path. The specific Java migration tool is a separate implementation decision.

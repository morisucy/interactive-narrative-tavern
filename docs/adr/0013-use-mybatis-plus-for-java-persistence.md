# Use MyBatis Plus for Java persistence

The Java backend will use MyBatis Plus for persistence instead of JPA/Hibernate. Flyway owns schema migrations, while MyBatis Plus owns application-side table mapping and query execution.

This fits the rebuild because the Java backend needs to preserve an existing PostgreSQL schema, port behavior from explicit Prisma queries, support admin and reporting-style lists, and keep permission, quota, and audit queries easy to inspect. MyBatis Plus gives the project direct SQL control with useful mapper conventions, avoiding ORM behavior that could obscure existing schema semantics.

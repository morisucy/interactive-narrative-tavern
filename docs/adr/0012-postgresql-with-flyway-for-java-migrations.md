# PostgreSQL with Flyway for Java migrations

The project will continue using PostgreSQL as its database while the Java backend takes ownership of schema migrations. We decided to use Flyway for Java-side migrations.

Flyway fits the current need: the initial Java migration can be a readable SQL baseline equivalent to the existing Prisma-managed PostgreSQL schema, followed by ordered SQL files for future changes. This keeps migration history easy to review and avoids introducing a heavier changelog abstraction while the backend is being rebuilt.

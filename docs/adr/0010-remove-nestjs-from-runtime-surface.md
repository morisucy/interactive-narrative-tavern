# Remove NestJS from the runtime surface

The Java backend rebuild replaces NestJS as the active backend implementation. We decided to remove NestJS from the runtime surface: local stack scripts, Docker packaging, CI validation, and user-facing documentation should target the Java backend.

The `apps/api` NestJS directory may remain temporarily as a read-only behavioral reference while Java ports the complete backend surface. It should not be used by default runtime commands, deployment paths, or new product work.

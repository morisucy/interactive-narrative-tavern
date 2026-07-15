# Migrate auth and user capabilities before gameplay

The Java migration should start with authentication, user identity, session capability payloads, permissions, and quota visibility before migrating gameplay sessions, LLM generation, uploads, admin screens, or ops-console behavior.

Most product surfaces depend on a stable authenticated user and capability model. Migrating gameplay or LLM first would preserve the current identity gaps, admin login contract drift, and quota enforcement ambiguity. Auth and user capabilities are therefore the first business migration slice after the Java foundation.

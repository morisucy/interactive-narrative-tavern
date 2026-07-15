# Full Java backend rebuild instead of minimal cutover

ADR-0008 established an immediate Java API cutover. We decided that this cutover should not be a minimal playable slice. The Java backend should directly rebuild the full backend product surface instead of first shipping only auth, saves, sessions, and the core gameplay loop.

The rebuild scope includes the player API, admin API, uploads, audit logging, ops-console, quota enforcement, server-owned LLM orchestration, seed/runtime behavior, and local deployment integration. NestJS remains useful only as a behavioral reference while Java rebuilds the complete backend surface.

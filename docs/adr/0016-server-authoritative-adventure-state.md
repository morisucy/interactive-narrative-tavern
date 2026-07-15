---
status: accepted
---

# Server-authoritative Adventure state

The Java backend is the sole authority for Adventure state. A client submits an Adventure identifier, its expected version, and player intent; the backend loads the current Adventure, enforces quota and version checks, performs generation and state transition, persists the Turn and new Adventure state, and returns the resulting state. Clients render and cache server responses but cannot submit authoritative attribute, history, pending-option, round-count, or ending snapshots. Adventure progression always requires the Java API. An explicit local/test-only direct-model mode may let the browser obtain a Narrative Proposal from an allowlisted loopback Ollama or LM Studio endpoint, but Java still validates and commits the resulting state; production-like profiles reject this mode and no client-only state fallback exists. This trades client-only flexibility for enforceable game rules, reliable recovery, auditable generation, and conflict-safe multi-client behavior.

---
status: accepted
---

# Adventure snapshot with an immutable Turn ledger

Persist each Adventure as its current materialized state and a monotonically increasing version, alongside an append-only ledger of completed Turns. A command carries the Adventure's expected version; committing a Turn appends its immutable record and updates the Adventure only when the stored version still matches, otherwise returning `ADVENTURE_VERSION_CONFLICT`. This preserves fast reads and the existing PostgreSQL shape while providing recovery, audit, and conflict detection without adopting full event sourcing.

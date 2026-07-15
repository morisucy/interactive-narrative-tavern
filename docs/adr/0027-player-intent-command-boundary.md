---
status: accepted
---

# Limit clients to Player Intent commands

Clients advance an Adventure only by submitting an idempotent `ChooseOption` or `FreeText` Player Intent with the expected Adventure version. Choices use opaque server-issued identifiers bound to the current version; the backend rejects stale or unknown Choices and computes all impacts and state changes. Opening, ending, and system Turns are server-originated, while abandoning an Adventure is a separate lifecycle command, preventing clients from submitting authoritative state, generated narrative, impacts, or fabricated Turn types.

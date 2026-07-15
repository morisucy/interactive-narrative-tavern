---
status: accepted
---

# Persist Draft Adventures before opening generation

Creating an Adventure first persists its world, character, initial state, Model Profile, and version as a Draft Adventure. Opening generation is a separate idempotent Generation Attempt; success appends the opening Turn and activates the Adventure, while failure releases its Quota Reservation and leaves the Draft available for retry or abandonment. Stale Drafts without a successful Turn may be removed by retention cleanup, avoiding long database transactions and loss of player setup when an external model call fails.

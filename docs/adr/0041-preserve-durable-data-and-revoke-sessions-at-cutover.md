---
status: accepted
---

# Preserve durable data and revoke sessions at cutover

Java cutover migrates Accounts, profiles, access assignments, Adventures, Characters, Turns, Worlds, upload metadata, Audit Logs, and required Usage while deliberately revoking all legacy Authentication Sessions and rebuilding caches, menu projections, and other derived state. Compatible password hashes remain usable and incompatible hashes require password reset. Invalid durable records enter an explicit migration quarantine with reconciliation reports rather than being silently deleted or repaired with fabricated relationships, and cutover validation compares counts, constraints, and sampled content.

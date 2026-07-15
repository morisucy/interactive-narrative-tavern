---
status: accepted
---

# Separate Adventure lifecycle from archive and retention

An Adventure moves from `DRAFT` to `ACTIVE`, then terminates as either `COMPLETED` after a canonical ending Turn or `ABANDONED` after explicit player abandonment; terminal Adventures do not reactivate, and resuming is inherent to `ACTIVE` rather than represented by a `PAUSED` state. Archive is an independent reversible visibility marker, while deletion is initially a soft-delete retention marker. This keeps narrative state distinct from list presentation and physical data retention.

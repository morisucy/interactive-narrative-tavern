---
status: accepted
---

# Update generation safety without changing pinned world rules

An Adventure continues to use the narrative content and Adventure Rules from its pinned World Revision, but each new Generation Attempt uses the latest compatible immutable Generation Policy Release for platform safety constraints, output contracts, and model adaptation. The Attempt records that release for auditability; if no active release is compatible with the pinned World Revision, Java rejects new generation explicitly until compatibility is restored, without silently migrating Adventure state, changing its lifecycle, or rewriting committed Turns.

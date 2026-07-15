---
status: accepted
---

# Keep official World Revisions in version-controlled manifests

Official World Revisions are authored as schema-validated JSON or YAML manifests in Git, reviewed and tested with code, and imported idempotently into PostgreSQL by stable identity and content hash. Changing official content creates a new immutable Revision; Admin may inspect, activate, retire, or select published Revisions but cannot edit their content in place. User-created Worlds remain database-owned and follow Publication Review, while a future editorial CMS is a separate project if non-developer official authoring becomes necessary.

---
status: accepted
---

# Query server state and store only local UI state

Player and admin frontends use the generated OpenAPI client with TanStack Query for Account, Adventure, Turn, World, quota, and administrative server state, including loading, cache invalidation, refetch, and mutation outcomes. Zustand remains only for browser-owned UI preferences, unsubmitted form and input drafts, and local test controls; authoritative Adventure data and access tokens are removed from persisted Zustand/localStorage state. This prevents a second client-side source of truth while retaining lightweight shared UI state.

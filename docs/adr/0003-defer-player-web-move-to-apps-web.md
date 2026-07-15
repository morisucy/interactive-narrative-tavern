# Defer moving the player web app to apps/web

The player-facing React app currently lives at the repository root, while the target commercial single-repo structure places it under `apps/web`. We decided that `apps/web` is the target location, but the physical move should wait until the first core Java API migration slice is stable.

This avoids combining backend runtime migration, API contract changes, build script changes, Docker changes, and frontend path movement in the same risky step. Until then, the root Vite app remains the active player web app, and new planning should treat `apps/web` as the intended destination rather than a second app to build in parallel. After M1 Java runtime cutover is stable, moving the root player app into `apps/web` is the first M2 task and remains a behavior-preserving mechanical change; the shared generated API client may be introduced under `packages/` during M1.

# Keep admin as an independent app

The repository already contains a separate `apps/admin` frontend for internal management and ops-console workflows. We decided to keep admin as an independent app instead of merging it into the player-facing React app as an `/admin` route.

Admin and player experiences have different audiences, permissions, layouts, release concerns, and operational risk. They should share backend authentication, authorization, capability, and menu contracts, but not the same frontend application lifecycle. The immediate admin work should be to align its login and API contract with the canonical auth behavior, not to merge apps.

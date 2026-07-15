---
status: accepted
---

# Use Quota Plans and Assignments as the single quota source

Quota Plans define reusable limits and capabilities, and time-bounded Quota Assignments determine the effective plan for each user. Usage records successful consumption, while Quota Reservations protect capacity during Generation Attempts. The duplicate `UserQuota` representation is migrated and retired rather than read or written alongside plan assignments; exceptional user-specific limits use explicit overrides instead of copying an entire quota policy.

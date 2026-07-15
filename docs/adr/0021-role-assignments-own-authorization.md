---
status: accepted
---

# Role assignments own authorization

`RoleDefinition`, `UserRoleAssignment`, and `RolePermission` are the sole source of role-based authorization, and a user may hold multiple Roles. The legacy single `User.role` value is migrated and retired rather than unioned with assignments; administrative role changes mutate assignments, and protected operations enforce specific Permissions instead of scattered `ADMIN` checks. Features govern product availability, Quotas govern consumption, and menus project effective access, but none of them grant authorization.

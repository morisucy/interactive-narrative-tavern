---
status: accepted
---

# Fix Permissions while allowing custom Roles and client menus

Java owns a stable, versioned catalog of Permissions that correspond to server-enforced product operations; administrators cannot invent permission codes with no backend behavior. Administrators may create and edit Roles by assigning those Permissions, configure Menu Grants separately for each Client Application, or start from built-in Role Templates whose later changes never silently rewrite existing Roles. Menus are a navigation projection only: showing a menu cannot grant API access, hiding one does not revoke an otherwise effective Permission, and every protected operation remains authorized by Java.

Permission metadata, catalog Reference Data, affected Role Templates, per-client menus, frontend route and action guards, and authorization tests ship in the same vertical feature slice. CI rejects protected endpoints without Permission metadata and dangling menu or template references, keeping the access model current throughout implementation instead of reconstructing it after feature completion.

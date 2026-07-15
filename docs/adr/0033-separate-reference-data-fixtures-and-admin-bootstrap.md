---
status: accepted
---

# Separate Reference Data, development fixtures, and admin bootstrap

Production Flyway migrations may create schema and system Reference Data such as Roles, Permissions, Features, Quota Plans, menus, and Model Profiles, but never default users or demonstration business records. Local, development, and test profiles create disposable accounts and examples through a separate fixture runner. Production creates its first administrator only through an explicit one-time bootstrap using deployment secrets, permitted when no administrator assignment exists and unable to reset an existing administrator implicitly.

---
status: accepted
---

# Expose an Account API over the legacy User table

The canonical Java domain and OpenAPI use Account for authenticated identity, Player for an Account participating in gameplay, and Character for the fictional persona within an Adventure. New endpoints use `/api/account/me` and `/api/admin/accounts` rather than User terminology. During migration, MyBatis maps Account onto the existing quoted `"User"` table so language cleanup does not require simultaneous physical table renaming; any database rename remains a separate post-cutover migration.

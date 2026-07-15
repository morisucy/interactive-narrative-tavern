---
status: accepted
---

# Expose an Adventure API over the legacy GameSession table

The canonical Java contract uses `/api/adventures` and Adventure terminology, eliminating ambiguity with Authentication Sessions. Player and admin clients migrate through the generated OpenAPI client, and the Java runtime does not retain a permanent `/api/sessions` alias. During the rebuild, MyBatis maps the Adventure model onto the existing quoted `"GameSession"` table so public-language cleanup does not coincide with a high-risk physical data rename; any table rename is a separate post-cutover migration.

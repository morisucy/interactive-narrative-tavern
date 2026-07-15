---
status: accepted
---

# Publish versioned configuration before activation

Quota Plan Revisions, Model Profile Revisions, Generation Policy Releases, and other behavior-changing versioned product configuration follow a `DRAFT -> VALIDATED -> ACTIVE -> RETIRED` lifecycle rather than taking effect on save. Active configuration is immutable, edits create a new Revision, and explicitly reactivating a compatible older Revision affects only future operations without rewriting Turns, Usage, Assignments, or audit history; activation, retirement, and reactivation require dedicated Permission, privileged step-up, and audit, while Safety Block remains a separate immediate protective control.

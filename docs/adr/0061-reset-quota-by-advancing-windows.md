---
status: accepted
---

# Reset quota by advancing windows, not clearing Usage

A Quota Plan has immutable Revisions that define one or more limits with recurring Quota Windows, such as daily generations, weekly tokens, and concurrent Attempts; a Quota Assignment pins a Revision until an explicit, audited, optionally scheduled migration. Entering a new window makes older Usage irrelevant to that limit without updating or deleting it, while remaining allowance is derived from the window's limit plus Adjustments minus Usage and Reservations. PostgreSQL Usage is authoritative, and window counters may be projected or cached for performance without making Redis a correctness dependency.

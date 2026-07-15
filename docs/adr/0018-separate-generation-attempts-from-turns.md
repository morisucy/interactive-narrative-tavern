---
status: accepted
---

# Separate Generation Attempts from Turns

A Turn exists only after generated output has been validated and committed as an Adventure state transition; failed, cancelled, timed-out, and retried generations remain Generation Attempts and never enter the immutable Turn ledger. Starting an attempt uses a short transaction to validate the expected Adventure version, establish idempotency, and reserve quota; the provider call runs outside any database transaction; completion uses another short transaction to append the Turn, update the Adventure, settle quota, and mark the attempt successful, while failure releases the reservation. Only one active Generation Attempt is allowed per Adventure.

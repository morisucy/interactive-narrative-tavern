---
status: accepted
---

# Model Account recovery mail by purpose

Account verification and password reset share one Mail Delivery contract with an explicit purpose, idempotency identity, protected recoverable payload boundary, and purpose-owned single-use token; they do not share interchangeable tokens or Account state transitions. Mail Delivery remains as a diagnostic and recovery fact after purpose-token retention cleanup, preserving an immutable token reference identity without preserving the raw token. A password reset atomically replaces the password and revokes every Authentication Session, may clear only a credential-failure lock, and never activates a Pending Account or restores an administratively disabled, banned, or deletion-pending Account. Provider adapters and the persisted Job Runner consume this contract, while local sinks remain gated Test Console behavior rather than a production fallback.

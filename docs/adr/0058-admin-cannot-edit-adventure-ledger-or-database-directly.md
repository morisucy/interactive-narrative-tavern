---
status: accepted
---

# Admin cannot edit Adventure state or durable data directly

Admin Console may inspect Adventure snapshots, Turns, Generation Attempts, rule and model versions, quota records, and appropriately protected LLM payloads, and may invoke bounded domain commands such as cancelling an active Attempt or applying a Safety Block. It cannot edit state, attributes, narrative, Choices, Events, Endings, or the immutable Turn ledger, rerun a committed Turn, or impersonate a Player; local and test failures are fixed in code, migrations, fixtures, or domain workflows and then reproduced from a clean rerun rather than patched with manual SQL. Production data repair, when unavoidable, uses a reviewed, tested, idempotent, audited repair migration or job instead of a generic database editor.

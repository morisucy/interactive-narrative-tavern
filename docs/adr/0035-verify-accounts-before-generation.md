---
status: accepted
---

# Verify Accounts before Adventure generation

Public commercial registration creates a Pending Account that may authenticate only for verification and basic account recovery operations. Email verification activates the Account and assigns its baseline Role, Features, and free Quota Plan; only Active Accounts may create Adventures or consume LLM quota. Verification and password-reset tokens are short-lived, single-use, and stored only as hashes, with enumeration-resistant responses and rate limits. Elevated Roles are never self-selected. Local and test profiles may explicitly enable a verification-bypass mode that activates newly registered Accounts without an email service; production-like profiles reject startup when bypass is enabled, making the test switch unavailable as a production fallback.

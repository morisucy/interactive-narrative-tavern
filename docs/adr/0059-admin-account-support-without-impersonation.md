---
status: accepted
---

# Support Accounts without impersonation or password access

Admin Console provides explicit, permission-checked, audited commands to disable or restore Accounts, assign Roles, Quota Plans, and Features, revoke Authentication Sessions, trigger verification or password-reset delivery, and recover a deletion-pending Account after identity verification. It never reveals or directly sets a password, issues an Account's access token, impersonates the Account, enters its Adventure as the Player, or bypasses production email verification; local and test profiles use fixtures and the separately guarded verification-bypass switch instead.

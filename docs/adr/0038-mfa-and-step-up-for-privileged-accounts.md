---
status: accepted
---

# Require MFA and step-up for privileged Accounts

Commercial production requires TOTP MFA for Accounts assigned privileged Roles, while every administrative endpoint enforces a specific Permission rather than a generic administrator guard. Role changes, Account disablement, Quota Assignment changes, Safety Blocks, sensitive generation-payload access, deployment actions, and retention holds require password-and-MFA step-up completed within the previous 10 minutes and emit a detailed Audit Log. Local and test profiles may explicitly bypass MFA, but production-like profiles cannot disable privileged-account MFA enforcement.

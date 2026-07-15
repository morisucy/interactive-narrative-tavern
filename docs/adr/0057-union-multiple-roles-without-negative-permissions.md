---
status: accepted
---

# Union multiple Roles without negative Permissions

An Account's effective Role-based Permissions and per-client Menu Grants are the union of all its assigned Roles; the initial authorization model has no deny Roles or negative Permission overrides. Account status, resource ownership, Feature policy, Quota, MFA, and step-up checks remain independent restrictions applied after Role resolution, avoiding ambiguous allow-versus-deny precedence while preserving non-role safety controls.

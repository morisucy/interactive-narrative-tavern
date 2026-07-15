---
status: accepted
---

# Jenkins owns deployment operations and status truth

Jenkins is the sole authority for pipeline execution, deployment, rollback, approvals, detailed logs, and their status. The admin application provides authorized Jenkins links and a read-only status projection populated through signed, replay-protected, idempotent webhooks, with low-frequency read-only reconciliation for missed events; each projected record links back to its Jenkins build. The Java API cannot trigger jobs or mutate projected status and does not store Jenkins execution credentials, keeping observation in the product administration surface while execution remains in the deployment control plane.

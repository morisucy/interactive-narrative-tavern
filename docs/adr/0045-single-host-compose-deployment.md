---
status: accepted
---

# Deploy the current product with single-host Docker Compose

The current delivery target is an immutable, version-tagged application stack deployed by Jenkins to single-host Docker Compose environments for local, staging, and production. Local development retains a one-file convenience configuration, while staging and production inject secrets through Jenkins credentials, host secret files, or a secret manager rather than repository configuration. PostgreSQL and MinIO use durable volumes and independent backups, Redis holds only rebuildable state, and Kubernetes or multi-node orchestration remains a separate future platform decision.

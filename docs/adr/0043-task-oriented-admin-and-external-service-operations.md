---
status: accepted
---

# Keep Admin task-oriented and service operations external

The Admin Console follows ownership boundaries. It directly performs permissioned product workflows owned by the Java domain, including Account control, Role and Quota Assignment, Feature policy, World review, Safety Blocks, Authentication Session revocation, Generation Attempt diagnosis, and Model Profile management, but never exposes arbitrary table or authoritative Adventure/Turn editing. External services and infrastructure expose only read-only summaries plus server-configured, allowlisted links to their owning consoles such as Jenkins, Grafana, pgAdmin, MinIO, or a secret manager. The Java API does not recreate those consoles, execute their operational commands, or store broad infrastructure credentials.

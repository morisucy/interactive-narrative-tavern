---
status: accepted
---

# Set production recovery objectives

Commercial production targets a recovery point objective of 15 minutes and a recovery time objective of 2 hours. PostgreSQL uses daily base backups with continuous WAL archiving, MinIO uses versioning and independent incremental backup, and encrypted copies live off-host with seven daily, four weekly, and twelve monthly retention points. Backups are checked automatically each month and restored in an isolated quarterly exercise; Java cutover and destructive migrations require a verified recovery point, while Admin shows only backup health summaries and leaves restoration to the operational runbook.

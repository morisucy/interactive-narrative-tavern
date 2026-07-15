---
status: accepted
---

# Keep billing and subscriptions outside the Java rebuild

The Java rebuild and commercial-readiness milestone provide administrable, time-bounded Quota Plans and Assignments but do not implement payment providers, orders, subscriptions, refunds, reconciliation, or invoicing. Billing is a separate future domain project informed by real usage data; when introduced, it grants or revokes Quota Assignments through a stable boundary and does not directly own Adventure or generation behavior. This keeps runtime migration and safe operation from being blocked by an unrelated financial workflow.

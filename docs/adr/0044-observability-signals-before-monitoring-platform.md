---
status: accepted
---

# Emit observability signals before deploying the monitoring platform

M1 makes the Java runtime observable through Actuator health, Micrometer metrics, structured JSON logs, trace identifiers, and capability health without requiring an external monitoring stack. M3 deploys Prometheus, Grafana, Alertmanager, and Loki for metrics, dashboards, alerts, and centralized logs, with the Admin Console showing summaries and linking to those tools. Tempo and full distributed tracing are deferred until independently deployed services make trace propagation materially useful.

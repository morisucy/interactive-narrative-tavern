---
status: accepted
---

# Java OpenAPI owns client contracts

The Java OpenAPI definition is the sole cross-application API contract, and both player and admin frontends consume generated TypeScript types and clients. JSON endpoints use one success envelope and one stable error envelope, with pagination represented consistently inside the success payload; permanent clients do not accept both Java envelopes and legacy NestJS response shapes. Transitional adapters remain isolated and disposable, while CI verifies that committed generated clients match the Java contract.

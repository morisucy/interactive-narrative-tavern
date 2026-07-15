---
status: accepted
---

# Bound fallback within a Model Profile

A Model Profile defines an ordered set of equivalent provider routes, and one Generation Attempt may make at most two provider requests across validation retry and provider fallback. Routing never silently crosses a profile's capability or cost tier; quota is reserved against the profile ceiling and settled against actual successful usage. Each provider request records its own model, latency, tokens, and outcome, while exhaustion fails the Generation Attempt, releases the reservation, and creates no Turn.

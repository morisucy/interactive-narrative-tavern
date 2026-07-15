---
status: accepted
---

# Use server-managed Model Profiles

Players select a stable Model Profile rather than a provider, model name, base URL, or API key. The Java backend resolves each profile to provider routing, fallback, health, cost, and capability policy, while local deployments normally configure Ollama or LM Studio on the server. An explicit local/test-only mode may let the browser call an allowlisted loopback Ollama or LM Studio endpoint without cloud credentials, then submit the Narrative Proposal to Java for authoritative validation and persistence; production-like profiles reject the mode, and it cannot satisfy server-generation cutover tests. Browser-direct cloud credentials are removed from the target runtime; bring-your-own-key is deferred and, if introduced later, must use server-side encrypted credentials rather than direct browser calls.

---
status: accepted
---

# Centralize non-production controls in a Test Console

All test-only bypasses, fakes, temporary integrations, and fault injection live in one Test Console that exists only when a local or test profile and an out-of-band `INTAVERN_TEST_CONSOLE_ENABLED` startup gate are both active; production-like profiles reject startup if the console or any bypass is enabled. It initially owns email-verification bypass, browser-direct allowlisted loopback Ollama/LM Studio, deterministic Fake LLM behavior, temporary provider connection tests, and generation timeout, failure, and cancellation scenarios, and implementation planning must audit existing test switches for inclusion rather than leaving scattered controls.

A temporary online provider is called through Java as an ephemeral `TEST_EPHEMERAL` Model Profile so normal Generation Attempt, cancellation, validation, and quota paths still run. Its API key remains only in server process memory, is never returned or logged, expires on disable, timeout, or restart, and its public HTTPS endpoint is validated against server-side request-forgery risks; browser-direct cloud credentials remain prohibited, while production Admin can compose Model Profiles only from deployment-registered Provider Routes.

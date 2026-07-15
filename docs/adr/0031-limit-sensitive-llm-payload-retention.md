---
status: accepted
---

# Limit sensitive LLM payload retention

Canonical narrative, Choices, and state changes remain with the Turn, while Generation Attempts retain operational metadata, usage, versions, error codes, and content hashes. Full raw prompts and provider responses are stored separately as encrypted sensitive payloads and are deleted after 30 days by default; credentials, authorization headers, and cookies are never captured. Access to retained raw payloads requires a dedicated Permission and produces an Audit Log entry, balancing generation diagnosis with player privacy and prompt confidentiality.

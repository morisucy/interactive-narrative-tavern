---
status: accepted
---

# LLM proposes narrative while Adventure Rules decide state

LLM output is an untrusted Narrative Proposal, not an authoritative state transition. Versioned Adventure Rules validate attribute identifiers and bounds, change magnitude, Choices, events, and ending eligibility before a Turn is committed; an invalid proposal may be regenerated once and otherwise fails its Generation Attempt with quota release. The immutable Turn records the raw proposal, validation outcome, rule version, prompt version, and final server-determined state change so narrative behavior remains auditable and reproducible.

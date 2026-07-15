---
status: accepted
---

# Server rules own Events and Endings

Versioned Adventure Rules in Java determine Event eligibility, weighted selection, cooldowns, effects, Ending eligibility, and Ending type. Server randomness is evaluated once and its selected result and rule version are committed with the Turn; replay reads that fact rather than rerunning randomness. LLM output may narrate an already selected Event or Ending but cannot trigger it or determine authoritative state, and browser Event/Ending engines are removed in favor of presentation-only components.

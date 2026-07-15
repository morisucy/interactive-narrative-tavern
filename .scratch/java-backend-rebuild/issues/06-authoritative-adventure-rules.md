Status: ready-for-agent
Milestone: M1
User stories: US-20, US-21, US-22, US-24, US-32, US-33

# Make Adventure Rules authoritative for state, Events, and Endings

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Move authoritative gameplay logic from browser and model output into deterministic versioned Adventure Rules. Narrative Proposals may suggest prose and outcomes, but Java validates and decides attribute changes, next Choices, Event selection/effects, Ending eligibility/type, and lifecycle transitions before a Turn can commit.

## Acceptance criteria

- [ ] Rule evaluation is selected from the Adventure's pinned World Revision and records its exact version with each Turn.
- [ ] Attribute identifiers, bounds, change magnitude, Choice structure, and state transitions are server validated.
- [ ] Event eligibility, weighting, cooldown, selection, and effects are evaluated once by Java and committed as facts.
- [ ] Ending eligibility and type are evaluated by Java; a committed Ending changes Active to Completed and rejects later Player Intent.
- [ ] Invalid Narrative Proposals may consume at most the bounded same-profile retry allowance and otherwise fail without a Turn.
- [ ] Client Event, Ending, impact, and random-state engines become presentation-only or are removed from the active journey.
- [ ] Deterministic rule tests cover boundaries, cooldowns, weighted selection with controlled randomness, ending precedence, and replay without rerandomization.
- [ ] A Fake LLM E2E reaches a normal Turn, an Event, and an Ending while verifying server-owned state.

## Blocked by

- [Issue 05](05-idempotent-player-intent-turns.md)

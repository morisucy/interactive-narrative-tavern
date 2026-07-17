Status: ready-for-human
Implementation: complete
Milestone: M1
User stories: US-20, US-21, US-22, US-24, US-32, US-33

# Make Adventure Rules authoritative for state, Events, and Endings

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Move authoritative gameplay logic from browser and model output into deterministic versioned Adventure Rules. Narrative Proposals may suggest prose and outcomes, but Java validates and decides attribute changes, next Choices, Event selection/effects, Ending eligibility/type, and lifecycle transitions before a Turn can commit.

## Acceptance criteria

- [x] Rule evaluation is selected from the Adventure's pinned World Revision and records its exact version with each Turn.
- [x] Attribute identifiers, bounds, change magnitude, Choice structure, and state transitions are server validated.
- [x] Event eligibility, weighting, cooldown, selection, and effects are evaluated once by Java and committed as facts.
- [x] Ending eligibility and type are evaluated by Java; a committed Ending changes Active to Completed and rejects later Player Intent.
- [x] Invalid Narrative Proposals may consume at most the bounded same-profile retry allowance and otherwise fail without a Turn.
- [x] Client Event, Ending, impact, and random-state engines become presentation-only or are removed from the active journey.
- [x] Deterministic rule tests cover boundaries, cooldowns, weighted selection with controlled randomness, ending precedence, and replay without rerandomization.
- [x] A Fake LLM E2E reaches a normal Turn, an Event, and an Ending while verifying server-owned state.

## Comments

Resolved on 2026-07-18.

- `intavern.adventure.v1` rules are part of the immutable World Revision manifest and define attribute bounds, Choice bounds, action effects, weighted/cooldown Events, Ending precedence, and maximum Turns.
- Java evaluates Rules once during the short completion transaction, commits the controlled random draw and selected Event/Ending facts, updates the Adventure snapshot/current attributes, and maps the physical `FINISHED` state to the product `COMPLETED` lifecycle.
- Each Turn stores the pinned World Revision as `ruleVersion`, the Generation Policy Release as `promptVersion`, the accepted raw Narrative Proposal, validation outcome, attribute changes, Event, and Ending facts.
- Invalid Narrative Proposals retry once with the same Model Profile Revision. `GenerationAttempt.providerRequestCount` is atomically bounded to two; terminal invalid output releases its Reservation and creates no Turn.
- Player Web progression now requires a Java-backed Adventure. Browser-direct LLM, Event, impact, random-state, and Ending decision paths were removed from the active journey; remaining Ending configuration is presentation-only.
- PostgreSQL Fake LLM coverage proves a normal Turn, Event, Ending, durable reload, exact rule/policy versions, accepted Proposal audit, two-request invalid-output bound, and rejection after completion.
- Two-axis review against `1a88526` found and fixed the browser-authority and version-conflation violations, then consolidated Opening/Intent Turn commit logic to prevent audit/settlement drift.
- Verification: `mvn test` (101 tests), `npm run openapi:check`, `npm run typecheck:api-client`, `npm run build`, and `npm run build:admin`.

## Blocked by

- [Issue 05](05-idempotent-player-intent-turns.md)

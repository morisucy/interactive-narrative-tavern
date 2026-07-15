Status: ready-for-agent
Milestone: M1
User stories: US-11, US-12, US-19, US-23, US-25, US-32

# Create a Draft Adventure and commit its Opening Turn

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Deliver the first playable tracer from Player Web through Java and PostgreSQL. A verified Account selects an active World Revision, creates a Character and Draft Adventure, chooses an eligible Model Profile, starts a persistent opening Generation Attempt, validates the Narrative Proposal, commits the first immutable Turn and Adventure snapshot, and enters Active state.

## Acceptance criteria

- [ ] Creating an Adventure persists its Character, pinned World Revision, preferred Model Profile, initial version, and Draft lifecycle before provider work begins.
- [ ] Opening generation creates a persistent idempotent Generation Attempt and initial Quota Reservation before calling Fake LLM or a configured route.
- [ ] Provider work occurs outside a database transaction.
- [ ] Successful validation appends exactly one Opening Turn, updates the snapshot/version, settles quota, and changes Draft to Active in one short commit transaction.
- [ ] Failure, malformed output, or timeout leaves the Adventure Draft, creates no Turn, and releases its Reservation.
- [ ] Retrying the same opening command returns the existing Attempt/result and cannot duplicate the Turn.
- [ ] Player Web reaches the generated opening through the v1 generated client without client-authored fallback narrative becoming a Turn.
- [ ] A real PostgreSQL Fake LLM E2E proves create, fail, retry, success, reload, and ownership behavior.
- [ ] The setup and loading experience is usable at the fixed desktop and mobile portrait viewports.

## Blocked by

- [Issue 02](02-v1-account-auth-and-access.md)
- [Issue 03](03-versioned-reference-data-and-test-console.md)

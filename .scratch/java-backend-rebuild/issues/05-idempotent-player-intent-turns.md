Status: ready-for-agent
Implementation: in-progress
Milestone: M1
User stories: US-13, US-14, US-15, US-16, US-19, US-20

# Commit idempotent Choice and FreeText Turns

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Advance an Active Adventure through the canonical Player Intent command boundary. The Player Web submits either an opaque current Choice id or bounded FreeText together with expected Adventure version and command id; Java owns context construction, generation, validation, snapshot update, and immutable Turn append.

## Acceptance criteria

- [ ] ChooseOption accepts only an opaque Choice issued for the current Adventure version and never trusts Choice text or client impact.
- [ ] FreeText is length-bounded, normalized, and represented as Player Intent rather than a state patch.
- [ ] Each command validates ownership, Active lifecycle, expected version, Account capability, one-active-Attempt rule, and idempotency before provider work.
- [ ] A successful command appends one Turn and atomically advances the Adventure snapshot and version.
- [ ] Stale expected versions return a stable conflict response with the current version and do not call the provider.
- [ ] Repeated command ids return the same Attempt/result and concurrent duplicates cannot create two Turns.
- [ ] Failed validation or provider work creates no Turn and leaves the prior snapshot unchanged.
- [ ] Turn list and Adventure detail expose committed facts required for reload without replaying generation or randomness.
- [ ] PostgreSQL concurrency tests cover two tabs, duplicate delivery, one-active-Attempt enforcement, and commit races.

## Progress

Implemented in the current vertical slice:

- Java exposes `POST /api/v1/adventures/{adventureId}/intents` for opaque Choice ids and bounded FreeText.
- Active lifecycle, ownership, expected version, one-active-Attempt, Choice membership, and command idempotency are enforced before provider work.
- Choice and FreeText Attempts reserve quota before generation and append immutable `OPTION` or `FREE_TEXT` Turns only after a successful proposal commit.
- Player Web uses the generated client for server-backed Choice and FreeText submission when the Adventure has a Java identity.
- PostgreSQL integration coverage proves Choice, FreeText, replay, stale version rejection, and committed Turn progression.

Remaining acceptance work is tracked for the next slice: richer conflict payloads, two-tab/concurrent commit tests, and cancellation/recovery integration with Issue 07.

## Blocked by

- [Issue 04](04-draft-adventure-opening-turn.md)

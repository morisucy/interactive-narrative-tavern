Status: ready-for-human
Implementation: complete
Milestone: M1
User stories: US-13, US-14, US-15, US-16, US-19, US-20

# Commit idempotent Choice and FreeText Turns

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Advance an Active Adventure through the canonical Player Intent command boundary. The Player Web submits either an opaque current Choice id or bounded FreeText together with expected Adventure version and command id; Java owns context construction, generation, validation, snapshot update, and immutable Turn append.

## Acceptance criteria

- [x] ChooseOption accepts only an opaque Choice issued for the current Adventure version and never trusts Choice text or client impact.
- [x] FreeText is length-bounded, normalized, and represented as Player Intent rather than a state patch.
- [x] Each command validates ownership, Active lifecycle, expected version, Account capability, one-active-Attempt rule, and idempotency before provider work.
- [x] A successful command appends one Turn and atomically advances the Adventure snapshot and version.
- [x] Stale expected versions return a stable conflict response with the current version and do not call the provider.
- [x] Repeated command ids return the same Attempt/result and concurrent duplicates cannot create two Turns.
- [x] Failed validation or provider work creates no Turn and leaves the prior snapshot unchanged.
- [x] Turn list and Adventure detail expose committed facts required for reload without replaying generation or randomness.
- [x] PostgreSQL concurrency tests cover two tabs, duplicate delivery, one-active-Attempt enforcement, and commit races.

## Comments

Resolved on 2026-07-18.

- Java exposes `POST /api/v1/adventures/{adventureId}/intents` for opaque Choice ids and bounded FreeText.
- Active lifecycle, ownership, expected version, one-active-Attempt, Choice membership, and command idempotency are enforced before provider work.
- Choice and FreeText Attempts reserve quota before generation and append immutable `OPTION` or `FREE_TEXT` Turns only after a successful proposal commit.
- Player Web uses the generated client for server-backed Choice and FreeText submission when the Adventure has a Java identity.
- PostgreSQL integration coverage proves Choice, FreeText, replay, stale version rejection, provider failure compensation, two-tab contention, one-active-Attempt enforcement, winner-only commit progression, and committed Turn progression.

- Conflict responses include the current Adventure version and active Attempt id; cancellation and process recovery remain explicitly owned by Issue 07.
- Quota window exhaustion and multi-metric allowance accounting remain the dedicated Issue 08 policy slice; this issue enforces the active account capability and reservation lifecycle boundary.
- Verification: `mvn test` (after this slice: 89 tests), `npm run openapi:check`, `npm run typecheck:api-client`, `npm run build`, and `npm run build:admin`.

## Blocked by

- [Issue 04](04-draft-adventure-opening-turn.md)

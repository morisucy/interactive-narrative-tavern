Status: ready-for-agent
Milestone: M1
User stories: US-19, US-34, US-35, US-36, US-37, US-38, US-39, US-40

# Enforce quota windows and append-only accounting

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Replace duplicate quota authority with versioned Plans, Assignments, recurring Windows, Reservations, immutable Usage, and append-only Adjustments. Integrate the ledger with every Generation Attempt and expose clear current allowance and reset information to the player.

## Acceptance criteria

- [ ] Quota Plan Revision and time-bounded Assignment are the only policy source; legacy per-user quota copies do not grant allowance.
- [ ] A Revision can define multiple metrics and windows, including generation count, token ceiling, and concurrent Attempt limit.
- [ ] Entering a new window excludes old Usage without clearing or updating historical records.
- [ ] Attempt start atomically checks all effective windows and creates one Reservation before provider work.
- [ ] Success converts the Reservation to immutable Usage using actual successful consumption; failure and cancellation release it.
- [ ] Recovery detects and reconciles expired Reservations without double-settling Usage.
- [ ] Admin/test correction appends a reasoned Adjustment rather than editing Usage.
- [ ] Player capability/query data shows limits, consumed, reserved, remaining, and reset boundaries without Redis being required for correctness.
- [ ] PostgreSQL concurrency and controlled-Clock tests cover window rollover, simultaneous Attempts, exhausted quota, cancellation, and Adjustment.

## Blocked by

- [Issue 05](05-idempotent-player-intent-turns.md)
- [Issue 07](07-generation-attempt-cancellation-and-recovery.md)

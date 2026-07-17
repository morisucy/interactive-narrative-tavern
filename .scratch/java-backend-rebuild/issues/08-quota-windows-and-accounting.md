Status: needs-triage
Milestone: M1
User stories: US-19, US-34, US-35, US-36, US-37, US-38, US-39, US-40

# Enforce quota windows and append-only accounting

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Replace duplicate quota authority with versioned Plans, Assignments, recurring Windows, Reservations, immutable Usage, and append-only Adjustments. Integrate the ledger with every Generation Attempt and expose clear current allowance and reset information to the player.

## Acceptance criteria

- [x] Quota Plan Revision and time-bounded Assignment are the only policy source; legacy per-user quota copies do not grant allowance.
- [x] A Revision can define multiple metrics and windows, including generation count, token ceiling, and concurrent Attempt limit.
- [x] Entering a new window excludes old Usage without clearing or updating historical records.
- [x] Attempt start atomically checks all effective windows and creates one Reservation before provider work.
- [x] Success converts the Reservation to immutable Usage using actual successful consumption; failure and cancellation release it.
- [x] Recovery detects and reconciles expired Reservations without double-settling Usage.
- [x] Admin/test correction appends a reasoned Adjustment rather than editing Usage.
- [x] Player capability/query data shows limits, consumed, reserved, remaining, and reset boundaries without Redis being required for correctness.
- [x] PostgreSQL concurrency and controlled-Clock tests cover window rollover, simultaneous Attempts, exhausted quota, cancellation, and Adjustment.

## Blocked by

- [Issue 05](05-idempotent-player-intent-turns.md)
- [Issue 07](07-generation-attempt-cancellation-and-recovery.md)

## Implementation

- `QuotaPlanAssignment` pins a concrete Revision. Authentication, capability projection, Adventure eligibility, and Attempt start all resolve that pinned Revision; legacy `UserQuota` rows are no longer written or read as allowance.
- `QuotaPlanLimit` defines generation-count, token-count, and concurrent-attempt limits over UTC day, week, or concurrent windows. Published limit children are immutable and Revision validation requires all three metrics.
- Public account activation assigns only an `ACTIVE` Quota Plan Revision. Existing Assignments continue to honor a pinned `RETIRED` Revision until explicit migration, while `DRAFT` and `VALIDATED` Revisions grant no runtime allowance.
- Attempt start locks the Account, evaluates every configured limit, and inserts one expiring Reservation before provider work. The token Reservation uses the pinned Model Profile Revision ceiling.
- Successful Turn commit settles the Reservation and appends immutable actual Usage. Failure and cancellation release it. Provider responses above the reserved token ceiling use the existing bounded fallback/failure path.
- Recovery reconciles expired Reservations only when the Attempt is terminal or its Job has no valid lease, then terminates an orphaned STARTED Attempt and releases capacity exactly once.
- Admin corrections append `QuotaAdjustment` and an `AuditLog` entry in one transaction. The database rejects Adjustment updates and deletes.
- The database rejects Usage updates and deletes and enforces that every Assignment's pinned Revision belongs to the same Plan. Daily and weekly limits are both seeded and evaluated from immutable Usage history.
- Player Web queries live allowance and renders limit, consumed, reserved, remaining, and reset time. Admin provides a permission-gated Quota and Usage workspace; menus expose entry points but Java permissions authorize APIs.

## Verification

- PostgreSQL HTTP tests cover actual-token settlement, simultaneous Attempt rejection, cancellation release, UTC daily and weekly rollover without history deletion, exhausted allowance after Adjustment, forbidden player correction, audit attribution, and idempotent expired-Reservation recovery.
- Empty-schema Flyway, Permission catalog/menu metadata, Reference Data validation, OpenAPI generation, generated-client typecheck, and the complete Java suite pass.
- Player Web and Admin production builds pass; Admin unit tests pass.
- Browser checks at 390x844 and 1440x900 cover both quota views with no horizontal overflow or fixed-navigation overlap.

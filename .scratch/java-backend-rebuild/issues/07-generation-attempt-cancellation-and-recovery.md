Status: ready-for-human
Milestone: M1
User stories: US-15, US-17, US-18, US-19, US-25, US-40, US-43, US-51

# Cancel and recover persistent Generation Attempts

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Complete Generation Attempt resilience around the working Turn path. Add explicit cancellation, disconnect/status recovery, bounded provider fallback, process-restart recovery, Job Runner leases, and race-safe finalization while preserving command idempotency and the immutable Turn boundary.

## Acceptance criteria

- [x] Browser refresh, closed connection, and network loss do not implicitly cancel an Attempt.
- [x] The client can recover Attempt status and final result by command id or the Adventure's active Attempt.
- [x] An explicit cancellation records cancellation intent, attempts to abort the provider call, and prevents commit when it wins the race.
- [x] Cancellation after a committed Turn reports completed and never rewrites or removes that Turn.
- [x] Provider routing makes at most two requests within the selected Model Profile and never silently crosses profile capability/cost boundaries.
- [x] A persisted Job Runner uses exclusive leases and idempotent at-least-once handlers to resume or terminate Attempts after process restart.
- [x] Recovery always settles or releases Quota Reservations and cannot leave an Adventure permanently locked without diagnostic state.
- [x] Named Test Scenarios cover disconnect, cancel-before-response, cancel/commit race, provider fallback, crash before call, crash after response, and duplicate redelivery.
- [x] Player Web exposes Stop and recovery states without allowing a second command while an Attempt is active.

## Blocked by

- [Issue 05](05-idempotent-player-intent-turns.md)

## Implementation

- Explicit Stop persists `CANCELLED` and `cancellationRequestedAt`, releases the Reservation, completes the Job, and signals an in-process `GenerationCancellation`; the database row lock decides the cancel/commit race.
- Attempt resources are queryable by command id or as the Adventure's active Attempt. Client disconnect has no cancellation side effect.
- `GenerationProviderRequest` records each request's pinned Model Profile Revision, allowed route, status, response, tokens, and failure. The existing atomic Attempt counter remains bounded to two.
- `GenerationJob` uses `FOR UPDATE SKIP LOCKED`, a lease owner/expiry, and delivery count. A READY or expired Job is delivered at least once; terminal handlers and Turn commit remain idempotent.
- Every delivery receives a unique lease owner used as a fencing token by Provider fact writes and Turn finalization. An expired delivery cannot commit after a replacement claim.
- Unexpected handler failures persist `lastErrorCode`; the third failed delivery terminates the Attempt with `RECOVERY_HANDLER_FAILURE`, releases its Reservation, and completes the Job. Simulated crash boundaries continue to wait for lease-based recovery.
- A PLANNED request resumes after restart. A persisted RECEIVED response is validated and committed without another provider call. A STARTED request with no durable response terminates as `RECOVERY_UNCERTAIN_PROVIDER` and releases quota rather than risking a silent duplicate request.
- Test Console fault scenarios are predefined, scoped, expiring, and one-shot for fallback, cancellation, and crash boundaries.
- Player Web persists only the active command recovery facts, blocks a second command, and exposes Stop, reconnect, refresh recovery, cancelled, failed, and completed transitions.
- Player Web opening and intent screens share one Generation Attempt protocol flow for start, terminal polling, command recovery with active-Attempt fallback, and explicit cancellation.
- If an uncertain start never reached Java, Player Web resubmits the same idempotent command only after both command and active-Attempt lookups return 404. If Java reports a different active Attempt, the client adopts its persisted kind, version, and command id before polling or cancellation.

## Verification

- PostgreSQL HTTP scenarios cover disconnect, cancel before response, late cancellation, cancel/commit race, bounded fallback, exclusive leases, crash before call, crash after response, uncertain response, and duplicate delivery.
- Named Test Console scenarios cover disconnect, cancel/commit race, duplicate redelivery, and bounded handler failure in addition to the provider and crash-boundary scenarios.
- Full Java, OpenAPI drift, generated client typecheck, Player Web build, and Admin build gates pass before review.

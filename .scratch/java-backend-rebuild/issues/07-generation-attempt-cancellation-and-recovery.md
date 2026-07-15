Status: ready-for-agent
Milestone: M1
User stories: US-15, US-17, US-18, US-19, US-25, US-40, US-43, US-51

# Cancel and recover persistent Generation Attempts

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Complete Generation Attempt resilience around the working Turn path. Add explicit cancellation, disconnect/status recovery, bounded provider fallback, process-restart recovery, Job Runner leases, and race-safe finalization while preserving command idempotency and the immutable Turn boundary.

## Acceptance criteria

- [ ] Browser refresh, closed connection, and network loss do not implicitly cancel an Attempt.
- [ ] The client can recover Attempt status and final result by command id or the Adventure's active Attempt.
- [ ] An explicit cancellation records cancellation intent, attempts to abort the provider call, and prevents commit when it wins the race.
- [ ] Cancellation after a committed Turn reports completed and never rewrites or removes that Turn.
- [ ] Provider routing makes at most two requests within the selected Model Profile and never silently crosses profile capability/cost boundaries.
- [ ] A persisted Job Runner uses exclusive leases and idempotent at-least-once handlers to resume or terminate Attempts after process restart.
- [ ] Recovery always settles or releases Quota Reservations and cannot leave an Adventure permanently locked without diagnostic state.
- [ ] Named Test Scenarios cover disconnect, cancel-before-response, cancel/commit race, provider fallback, crash before call, crash after response, and duplicate redelivery.
- [ ] Player Web exposes Stop and recovery states without allowing a second command while an Attempt is active.

## Blocked by

- [Issue 05](05-idempotent-player-intent-turns.md)

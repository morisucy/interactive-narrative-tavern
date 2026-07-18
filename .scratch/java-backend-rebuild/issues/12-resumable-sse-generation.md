Status: needs-triage
Milestone: M2
User stories: US-15, US-17, US-18, US-19, US-51, US-54

# Stream Generation Attempts over resumable SSE

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Add progressive narrative delivery to the existing persistent Generation Attempt workflow without changing Turn or quota semantics. Streaming is a transport projection of an Attempt: disconnect, reconnect, cancellation, fallback, restart, and final commit continue to be governed by the same command and status resources.

## Implementation Notes

- Added a Java SSE attachment endpoint for an existing `adventureId + commandId`; it emits persisted Attempt snapshots and a terminal `done` event without starting generation or cancelling on disconnect.
- Added a Player Web parser and generation-flow integration that carries `lastEventId` across bounded reconnects, projects persisted narrative progress, falls back to status polling, and keeps cancellation on the existing command endpoint.
- The current Narrative Model Client still returns a complete validated Proposal, so this slice intentionally does not claim token-level provider chunking.

## Verification Notes

- `npm run test --prefix apps/web` passes, including Vitest coverage for CRLF/chunk-safe parsing, malformed JSON, EOF, `lastEventId` reconnect, persisted progress projection, status fallback, and disconnect-without-cancel.
- Java compile/package and API client typecheck pass.
- Generated-client drift checking passes with `INTAVERN_OPENAPI_SKIP_JAVA_TEST=true`; the OpenAPI response is declared as `text/event-stream` string. Live contract regeneration remains blocked on this host because Docker/Testcontainers is unavailable; rerun `npm run openapi:update` with Docker before completion.
- Full browser journey, Java MockMvc stream coverage, and provider-level chunking remain open. The current provider contract returns one validated Proposal, so no token-level streaming is claimed.

## Acceptance criteria

- [ ] Streaming starts or attaches to one persistent Attempt identified by command id and cannot create an independent Turn path.
- [ ] Chunks are presentation-only until Java validates the complete Narrative Proposal and commits the Turn.
- [ ] Client disconnect does not cancel; reconnect can resume from a supported cursor or fall back to status/result recovery without duplicate provider work.
- [ ] Explicit Stop uses the same Generation Cancellation command and handles cancel/commit races consistently with synchronous generation.
- [ ] Failed, truncated, malformed, or interrupted streams create no Turn and correctly settle Reservations.
- [ ] Java restart and Job Runner recovery produce a terminal, queryable Attempt state even when a stream connection is gone.
- [ ] Player Web exposes progressive, reconnecting, cancelled, failed, and completed states on mobile and desktop without layout shift or overlap.
- [ ] Fake LLM tests cover chunking, late chunks, duplicate events, disconnect, reconnect, cancellation, fallback, and exactly-one Turn commit.

## Blocked by

- [Issue 07](07-generation-attempt-cancellation-and-recovery.md)
- [Issue 11](11-move-player-web-to-apps-web.md)

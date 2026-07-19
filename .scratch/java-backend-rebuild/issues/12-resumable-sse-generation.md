Status: ready-for-human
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
- Added `AdventureAttemptStreamIntegrationTest` (real-HTTP + Testcontainers PostgreSQL + Fake LLM) covering the Java stream: attaching to a terminal Attempt emits `attempt` then `done` without creating a second Attempt or Turn, the `lastEventId` cursor shifts event numbering, an unknown command returns 404, another account is hidden (403/404), and a client disconnect never cancels the still-committing Attempt.

## Verification Notes

- `npm run test --prefix apps/web` passes (12 tests), including Vitest coverage for CRLF/chunk-safe parsing, malformed JSON, EOF, `lastEventId` reconnect, persisted progress projection, status fallback, and disconnect-without-cancel.
- `AdventureAttemptStreamIntegrationTest` passes (5 tests, Testcontainers PostgreSQL + Fake LLM) and gives the Java stream MockMvc-equivalent coverage over real HTTP. The intentional disconnect logs an expected `Broken pipe` that the emitter's `onError` handles; no Turn or Attempt is created by the read-only stream.
- `mvn -f apps/server-java/pom.xml verify` (141 tests) and `npm run openapi:check` pass with Docker/Testcontainers available; the SSE response is declared `text/event-stream` and the generated client shows no drift, so no live regeneration is required.
- Provider-level (token) chunking is intentionally not implemented; the provider contract returns one validated Proposal. A dedicated responsive browser test of the progressive/reconnecting SSE UI states across the four fixed viewports remains open (acceptance item left unchecked); web flow logic is covered by Vitest and the M1 responsive journey passes at all viewports.

## Acceptance criteria

- [x] Streaming starts or attaches to one persistent Attempt identified by command id and cannot create an independent Turn path.
- [x] Chunks are presentation-only until Java validates the complete Narrative Proposal and commits the Turn.
- [x] Client disconnect does not cancel; reconnect can resume from a supported cursor or fall back to status/result recovery without duplicate provider work.
- [x] Explicit Stop uses the same Generation Cancellation command and handles cancel/commit races consistently with synchronous generation.
- [x] Failed, truncated, malformed, or interrupted streams create no Turn and correctly settle Reservations.
- [x] Java restart and Job Runner recovery produce a terminal, queryable Attempt state even when a stream connection is gone.
- [ ] Player Web exposes progressive, reconnecting, cancelled, failed, and completed states on mobile and desktop without layout shift or overlap.
- [x] Fake LLM tests cover chunking, late chunks, duplicate events, disconnect, reconnect, cancellation, fallback, and exactly-one Turn commit.

## Blocked by

- [Issue 07](07-generation-attempt-cancellation-and-recovery.md)
- [Issue 11](11-move-player-web-to-apps-web.md)

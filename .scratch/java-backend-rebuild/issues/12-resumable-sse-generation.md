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
- `AdventureAttemptStreamIntegrationTest` passes (5 tests, Testcontainers PostgreSQL + Fake LLM) and gives the Java stream MockMvc-equivalent coverage over real HTTP. The intentional disconnect does not create a Turn or Attempt through the read-only stream.
- The latest repository-wide `mvn -f apps/server-java/pom.xml verify` passes 224/224 tests with 0 failure, 0 error, and 0 skip. The PostgreSQL/Testcontainers `OpenApiContractTest` passes 2/2, and `npm run openapi:check` shows no generated-client drift. The earlier 141-test count described the smaller suite at initial issue verification and is no longer the current repository total.
- Provider-level (token) chunking is intentionally not implemented; the provider contract returns one validated Proposal. A dedicated responsive browser test of the progressive/reconnecting SSE UI states across the four fixed viewports remains open (acceptance item left unchecked); web flow logic is covered by Vitest and the M1 responsive journey passes at all viewports.

## P1 Follow-up: disconnect error handling

- The latest full verification observed the expected socket-level `Broken pipe` after an intentional client disconnect, followed by a second exception: the global exception handler attempted to write an ordinary JSON error body to the already negotiated `text/event-stream` response, causing `HttpMessageNotWritableException`.
- The functional test still passes and no duplicate provider work, Attempt, or Turn was observed. That is evidence for the persistence semantics only; it is not evidence that the transport error path is clean.
- P1 remains open until committed SSE responses bypass the ordinary JSON exception writer (or the disconnect exception is consumed at the SSE boundary), with a regression assertion that disconnect does not produce the secondary `HttpMessageNotWritableException`.

## Acceptance criteria

- [x] Streaming starts or attaches to one persistent Attempt identified by command id and cannot create an independent Turn path.
- [x] Chunks are presentation-only until Java validates the complete Narrative Proposal and commits the Turn.
- [x] Client disconnect does not cancel; reconnect can resume from a supported cursor or fall back to status/result recovery without duplicate provider work.
- [x] Explicit Stop uses the same Generation Cancellation command and handles cancel/commit races consistently with synchronous generation.
- [x] Failed, truncated, malformed, or interrupted streams create no Turn and correctly settle Reservations.
- [x] Java restart and Job Runner recovery produce a terminal, queryable Attempt state even when a stream connection is gone.
- [ ] Player Web exposes progressive, reconnecting, cancelled, failed, and completed states on mobile and desktop without layout shift or overlap.
- [x] Fake LLM tests cover chunking, late chunks, duplicate events, disconnect, reconnect, cancellation, fallback, and exactly-one Turn commit.
- [ ] Intentional SSE client disconnect does not fall through to the global JSON exception handler or emit a secondary `HttpMessageNotWritableException`.

## Blocked by

- [Issue 07](07-generation-attempt-cancellation-and-recovery.md)
- [Issue 11](11-move-player-web-to-apps-web.md)

Status: needs-triage
Milestone: M1
User stories: US-07, US-13, US-14, US-17, US-18, US-23, US-25, US-34, US-53, US-54

# Complete responsive Adventure list, resume, and query state

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Finish the Player Web journey around the authoritative Java API. Move Account, World, Adventure, Turn, Attempt, and Quota server state into TanStack Query; keep Zustand limited to local setup and presentation state; support list, resume, reload, model-profile selection, Stop/recovery, and responsive gameplay from phone to desktop.

## Acceptance criteria

- [ ] Adventure list, detail, Turns, active Attempt, Quota, Account, and World data use generated client query/mutation hooks with explicit invalidation.
- [ ] Zustand no longer owns an authoritative copy of server Adventure state or provider credentials.
- [ ] Browser refresh during idle play restores the latest Adventure and Choices from Java.
- [ ] Browser refresh during generation restores the active Attempt and eventual Turn without duplicate submission.
- [ ] Players can select an eligible Model Profile between Turns, while active Attempts remain pinned to their original Revision.
- [ ] Loading, empty, conflict, quota exhausted, degraded provider, cancellation, failure, and retry states are complete.
- [ ] The full M1 journey works at 360x800, 390x844, 768x1024, and 1440x900 with no incoherent overlap or inaccessible controls.
- [ ] Mobile behavior handles dynamic viewport height, safe areas, virtual keyboard, touch targets, scrolling, and reduced motion.
- [ ] Playwright screenshots and E2E cover register/login, create, opening, Choice, FreeText, Stop/recover, Event, Ending, list, resume, and logout.

## Implementation Notes

- Player adventure list, options, detail, and active Attempt now have explicit TanStack Query keys and query option factories.
- Zustand no longer persists or owns the server adventure list. It retains only the current presentation projection and the persisted command pointer needed to recover an in-flight Attempt after reload.
- Java exposes a version-checked model-profile change endpoint. It rejects non-ACTIVE adventures, stale versions, in-flight Attempts, and ineligible profiles; each GenerationAttempt still captures its selected ModelProfileRevision.
- Generation completion writes the authoritative payload into Query Cache and invalidates list/detail/active-Attempt/quota queries.
- The obsolete `/api/sessions` save/delete path is no longer called by the Player Web flow. The Java API is the only adventure persistence path.
- Refreshing with an idle persisted Adventure now fetches its Java detail and re-enters gameplay automatically; returning to setup clears that local resume pointer.
- Provider API keys are excluded from the persisted Zustand slice and removed from older persisted state during migration.
- Active Attempt lookup on resume uses the shared Query cache, and model-profile changes use a mutation with explicit Adventure invalidation.
- Model-profile eligibility keeps a pinned RETIRED World Revision usable for an existing Adventure while still checking active policy/model/quota eligibility.

## Verification Notes

- `npm run build`, `npm run openapi:check` with the Java Docker-backed contract test skipped, and `npm run typecheck:api-client` pass.
- `mvn -DskipTests compile` passes.
- The full OpenAPI contract test and PostgreSQL integration suite require a running Docker daemon; this environment currently has no reachable Docker socket.
- Browser/Playwright coverage for all listed journeys remains a follow-up acceptance task.

## Blocked by

- [Issue 06](06-authoritative-adventure-rules.md)
- [Issue 07](07-generation-attempt-cancellation-and-recovery.md)
- [Issue 08](08-quota-windows-and-accounting.md)

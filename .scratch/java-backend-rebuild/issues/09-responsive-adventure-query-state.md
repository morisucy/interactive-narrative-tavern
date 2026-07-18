Status: ready-for-human
Milestone: M1
User stories: US-07, US-13, US-14, US-17, US-18, US-23, US-25, US-34, US-53, US-54

# Complete responsive Adventure list, resume, and query state

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Finish the Player Web journey around the authoritative Java API. Move Account, World, Adventure, Turn, Attempt, and Quota server state into TanStack Query; keep Zustand limited to local setup and presentation state; support list, resume, reload, model-profile selection, Stop/recovery, and responsive gameplay from phone to desktop.

## Acceptance criteria

- [x] Adventure list, detail, Turns, active Attempt, Quota, Account, and World data use generated client query/mutation hooks with explicit invalidation.
- [x] Zustand no longer owns an authoritative copy of server Adventure state or provider credentials.
- [x] Browser refresh during idle play restores the latest Adventure and Choices from Java.
- [x] Browser refresh during generation restores the active Attempt and eventual Turn without duplicate submission.
- [x] Players can select an eligible Model Profile between Turns, while active Attempts remain pinned to their original Revision.
- [x] Loading, empty, conflict, quota exhausted, degraded provider, cancellation, failure, and retry states are complete.
- [x] The full M1 journey works at 360x800, 390x844, 768x1024, and 1440x900 with no incoherent overlap or inaccessible controls.
- [x] Mobile behavior handles dynamic viewport height, safe areas, virtual keyboard, touch targets, scrolling, and reduced motion.
- [x] Playwright screenshots and E2E cover register/login, create, opening, Choice, FreeText, Stop/recover, Event, Ending, list, resume, and logout.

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
- Adventure options now expose bounded, server-derived attribute and Talent metadata. Character creation uses the pinned World Revision attribute identifiers, initial values, and bounds instead of browser-only theme defaults.
- Idle refresh recovery no longer leaves the global loading state stuck when switching from setup to gameplay; its request lifecycle is independent of the phase it changes.
- Player layout uses dynamic viewport height, safe-area offsets, stable 44px touch targets, fixed-navigation clearance, and global reduced-motion handling.
- The isolated E2E runner provisions temporary PostgreSQL, Java API, and Player Web processes, activates the versioned M1 bundle through application services, and cleans all resources on completion. It supports an optional single-project diagnostic selector while defaulting to all required viewports.

## Verification Notes

- The isolated Java-owned Player journey passes at 360x800, 390x844, 768x1024, and 1440x900: Playwright reports 4/4 passing in 3.1 minutes and records login, opening, recovered Event, and Ending screenshots for every viewport.
- The journey covers local verification-bypass registration, logout/login, preset selection, server-authoritative character creation, Opening, model-profile switch with stale-version 409 protection, Choice, FreeText, provider fallback, malformed and empty proposal failures with retry, degraded provider failure with retry, quota exhaustion/refresh/retry, Stop after reload, disconnected-attempt recovery after reload, Event, Save & Exit, list resume, Ending, and final logout without duplicate submission.
- Java full Maven passes 141/141 with PostgreSQL 16 Testcontainers. The final suite includes the Adventure options contract assertion and model-profile CAS integration coverage.
- Player Vitest passes 12/12, Player build passes, Admin build passes, API client typecheck passes, and `git diff --check` is clean.
- OpenAPI contract passes 2/2 against PostgreSQL Testcontainers; generated TypeScript drift and API client typecheck both pass.

## Blocked by

- [Issue 06](06-authoritative-adventure-rules.md)
- [Issue 07](07-generation-attempt-cancellation-and-recovery.md)
- [Issue 08](08-quota-windows-and-accounting.md)

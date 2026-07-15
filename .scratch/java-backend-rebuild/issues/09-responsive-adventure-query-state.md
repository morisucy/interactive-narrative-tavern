Status: ready-for-agent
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

## Blocked by

- [Issue 06](06-authoritative-adventure-rules.md)
- [Issue 07](07-generation-attempt-cancellation-and-recovery.md)
- [Issue 08](08-quota-windows-and-accounting.md)

Status: ready-for-agent
Milestone: M2
User stories: US-22, US-23, US-26, US-32, US-54

# Deliver New Game Plus through Adventure Legacy

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Replace browser cycle state with a server-owned Legacy relationship. Starting New Game Plus from a Completed Adventure creates a new Draft Adventure and new Character, derives only versioned allowed benefits through Java Rules, and preserves the predecessor Adventure and Turn ledger unchanged.

## Acceptance criteria

- [ ] Only an owned Completed Adventure eligible under its pinned Rules can start New Game Plus.
- [ ] Starting creates a new Adventure id and Character id and records an immutable predecessor Legacy relationship.
- [ ] Derived benefits are calculated by versioned Java Rules and stored as explicit facts; browser payloads cannot supply authoritative carry-over state.
- [ ] The predecessor remains Completed, readable, and unchanged and cannot receive new Player Intent.
- [ ] Repeating the same New Game Plus command is idempotent and cannot create duplicate successor Adventures.
- [ ] List/detail APIs expose predecessor/successor context without treating the same Character as reused.
- [ ] Player completion and New Game Plus setup flows work on phone, tablet, and desktop.
- [ ] Tests cover eligibility, idempotency, rule-versioned benefits, ownership, blocked World Revision, and successor opening failure/recovery.

## Blocked by

- [Issue 06](06-authoritative-adventure-rules.md)
- [Issue 11](11-move-player-web-to-apps-web.md)

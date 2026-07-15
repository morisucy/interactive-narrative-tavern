Status: ready-for-agent
Milestone: M2
User stories: US-30, US-31, US-43, US-45, US-47, US-55

# Deliver Content Governance and Audit Admin workspaces

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Deliver the Admin workspaces for World/Revision review, Publication Review, Safety Block, upload cases, and searchable Audit. The workflows must surface immutable evidence and bounded decisions without becoming a database editor or allowing an administrator to rewrite Adventure history.

## Acceptance criteria

- [ ] Content queues separate automated validation, Publication Review, Safety Block, upload failure, and pinned-Adventure impact.
- [ ] Authorized reviewers can make supported decisions with reason/evidence while immutable source revisions remain unchanged.
- [ ] Safety actions require dedicated Permission and produce immediate, visible capability effects and Audit records.
- [ ] Audit search covers actor, action, target, time, result, traceId, Permission, step state, and relevant correlation ids.
- [ ] Raw LLM payload visibility is separately protected and defaults to redacted summaries.
- [ ] Admin cannot edit Turn content, Adventure state, database rows, official manifest content, or arbitrary object-storage data.
- [ ] Responsive queue/detail views remain usable on phone and preserve comparison context on wider screens.
- [ ] Tests cover queue membership, review races, safety precedence, redaction, authorization, pagination, filtering, and audit completeness.

## Blocked by

- [Issue 14](14-world-review-publication-and-safety.md)
- [Issue 16](16-player-support-and-access-admin.md)

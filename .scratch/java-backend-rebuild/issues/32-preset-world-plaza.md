Status: needs-triage
Milestone: M2
User stories: US-27, US-28, US-29, US-30, US-31, US-32, US-45

# Build a reviewed preset World plaza

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## Why this is deferred

P0 startup, login, Admin access, playable World selection, and the first real-model player journey must be stable before catalog expansion resumes.

The P0 recovery restored the ten legacy preset themes as Git-authored official World manifests so that the existing playable selection is not empty. This is prerequisite data restoration, not delivery of the plaza: paging, search, community upload, visibility, review, safety, and publication journeys remain deferred and all acceptance criteria below stay open.

## What to build

Provide one discoverable World plaza for Player Web and Admin Console. Players and administrators may both create or upload World content through the same Java-owned validation pipeline. Uploading does not publish content and an administrator identity does not bypass safety or publication review.

Official preset Worlds remain version-controlled manifests. The legacy browser-only presets in `apps/web/src/worldConfigs.ts` must be migrated into immutable official World Revisions before they appear as playable plaza entries; the browser must not treat those static definitions as authoritative state.

## Access and visibility model

- A creator can use a passing private Revision immediately.
- `UNLISTED` content is accessible only through an explicit link and normal authorization checks.
- A plaza entry requires an ACTIVE Revision, a passing safety assessment, no active Safety Block, and an APPROVED Publication Review.
- Administrators may upload as creators. Review and Safety Block actions require their separate Permissions and produce AuditLog records.
- Official presets are imported from Git-authored manifests and are not edited free-form in Admin.
- Player Web and Admin Console consume the same catalog API with client-specific presentation and actions.

## Implementation notes (2026-07-27 MVP slice — publication journey and grouped display)

This increment closes the creator-to-player publication loop on top of the
existing Issue 14 backend; the full catalog API and remaining acceptance
criteria below stay open.

- Player Web now has the "我的世界" journey: the custom-world view lists the
  creator's own Revisions with visibility/safety/review badges and offers
  state-driven "提交公开审核" (optional per-line evidence, admin-console
  semantics: max 20 lines of 500 chars) and "撤回审核" using the existing
  `publication-reviews` endpoints. CONFLICT responses are translated from the
  server `conflictData` into user-readable reasons.
- `GET /api/v1/adventures/options` now returns `official` and `owned` flags
  (`World.official`, owner match) and Player Web groups the selection into
  官方世界 / 社区广场 / 我的世界 with badges, plus an empty-state prompt for
  the community group. Eligibility continues to come from the shared
  `listAdventureOptions` SQL (ACTIVE + not blocked + APPROVED public, or the
  creator's own passing Revision), so no visibility rule changed.
- Still open, unchanged: dedicated catalog API with paging/search/theme tags
  and stable sorting, UNLISTED link access, shared upload quota policy,
  administrator-as-creator journeys, legacy preset inventory/migration, and
  the combined desktop+mobile discovery E2E for the full plaza.

### Verification (2026-07-27)

- Java: `WorldGovernanceIntegrationTest` adds a projection/flags test (private
  list review-state lifecycle none→SUBMITTED→WITHDRAWN→resubmit→APPROVED with
  attempt/version, visibility PRIVATE→PUBLIC, and official/owned option flags
  for creator/player/official worlds); focused World suite 14/14 and the full
  `mvn clean verify` 382/382 pass. OpenAPI regenerated with client typecheck;
  Player Vitest 30/30 (new `worldPublication` action/evidence/conflict tests);
  access drift 10/10, P0 unit 36/36, cutover 10/10 unchanged.
- Real browser journey on the deployed local stack (Fake LLM scenario):
  tester saw grouped 官方世界/社区广场(空态)/我的世界, submitted a world for
  review from 我的世界 (badge 审核中), withdrew it (badge 已撤回, resubmit
  offered), and a competing API submission while the dialog was open produced
  the translated CONFLICT notice; Admin approved in Content Governance
  (queue 1→0); the ordinary player then saw the world under 社区广场 with a
  社区 badge and started an Adventure pinned to that Revision (ROUND 1
  reached); a second submitted world was rejected and shows 未通过 with
  resubmission offered while its World stays PRIVATE. A 375px viewport run of
  the list, badges, and actions had no horizontal overflow. The only console
  errors were the expected cookie-less refresh 403 and pre-existing 404
  probes (no active attempt; cross-account idle-restore denied by ownership).

## Acceptance criteria

- [ ] Catalog API supports paging, search, theme/tags, official/community filters, and stable sorting.
- [x] Player Web shows eligible official and community Worlds and can start an Adventure pinned to the selected immutable Revision.
- [ ] Player and administrator uploads share validation, quota, ownership, safety, and publication workflows.
- [ ] Private, unlisted, public, rejected, retired, and blocked Revisions never leak across their visibility rules.
- [ ] The legacy browser preset set is inventoried and migrated as reviewed official manifests with stable codes and revision history.
- [ ] Admin can review submissions and inspect validation/safety evidence but cannot directly mutate published Revision content.
- [ ] Desktop and mobile browser journeys cover upload, private play, review, plaza discovery, and starting an Adventure.
- [ ] Permission, menu, OpenAPI client, audit, PostgreSQL, MinIO, and E2E checks ship in the same vertical slices.

## Blocked by

- P0 system gates in `docs/analysis/2026-07-20-system-reassessment-and-recovery-plan.md`
- [Issue 13](13-private-custom-world-revisions.md)
- [Issue 14](14-world-review-publication-and-safety.md)

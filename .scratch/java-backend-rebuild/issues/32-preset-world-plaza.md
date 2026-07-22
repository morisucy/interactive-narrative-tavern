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

## Acceptance criteria

- [ ] Catalog API supports paging, search, theme/tags, official/community filters, and stable sorting.
- [ ] Player Web shows eligible official and community Worlds and can start an Adventure pinned to the selected immutable Revision.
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

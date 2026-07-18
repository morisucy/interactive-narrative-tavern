Status: needs-triage
Milestone: M2
User stories: US-28, US-29, US-32, US-44, US-54

# Create and privately use custom World Revisions

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Allow an eligible creator to submit custom World content through Java, store source assets and metadata, run automated parsing and safety/shape checks, create an immutable private World Revision, and use it in a new Adventure without waiting for public review. All generation still passes through Java Rules and the normal Attempt/Quota path.

## Implementation Notes

- Added Java private World endpoints for model-generated text, structured manifests, source-file upload, owned revision listing, and upload status.
- Text/file input is processed through the Java `NarrativeModelClient`; the browser no longer turns a model response into authoritative World state.
- Model-backed creation uses persisted `CUSTOM_WORLD` Generation Attempts, quota reservations/usages, provider requests, bounded worker leases, and Generation Jobs. Command IDs make completed requests replayable.
- Added immutable World Revision creation with server-assigned World identity/revision numbers, SHA-256 duplicate detection, JSON Schema plus Adventure Rules validation, independent baseline Safety Assessment, and private-owner visibility in Adventure selection SQL.
- MinIO objects use private random keys and bounded MIME/size/UTF-8 handling. MinIO errors are reported as a custom-world capability failure rather than changing database readiness.
- Existing Adventures keep the original World identity/name and pinned Revision when a creator creates a later revision.

## Verification Notes

- Focused Java safety/service/controller tests, Fake LLM custom-world coverage, Web tests/build, API client typecheck, and static OpenAPI check pass locally.
- PostgreSQL/MinIO Testcontainers rehearsal and responsive browser journey remain required before this Issue can be marked complete.

## Acceptance criteria

- [ ] Upload and structured-entry flows enforce size, content type, ownership, and safe object handling before persistence.
- [ ] MinIO failure degrades upload/custom-World capability without making the entire API unready.
- [ ] Java creates a stable World and immutable Revision only through validated domain workflows; no browser-authored snapshot becomes authoritative directly.
- [ ] Automated checks report actionable validation and Safety Block outcomes without conflating them with Publication Review.
- [ ] The creator can select a passing private Revision for a Draft Adventure while other Accounts cannot access it.
- [ ] An Adventure pins the selected Revision and remains unaffected by later creator edits, which create a new Revision.
- [ ] Player upload, validation, correction, and private-play flows are responsive and accessible at all fixed viewports.
- [ ] PostgreSQL/MinIO integration and Fake LLM E2E cover success, invalid content, duplicate upload, object failure, ownership, and private play.

## Blocked by

- [Issue 03](03-versioned-reference-data-and-test-console.md)
- [Issue 11](11-move-player-web-to-apps-web.md)

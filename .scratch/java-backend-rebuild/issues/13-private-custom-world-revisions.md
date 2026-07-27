Status: ready-for-human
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
- Fixed a latent migration defect (`V22__custom_world_intent_check.sql`): V17 added `CUSTOM_WORLD` to `GenerationAttempt_kind_check` but left `GenerationAttempt_intent_check` at OPENING/CHOICE/FREE_TEXT only, so every model-backed custom-World attempt violated the check and failed with a 500 before any model call. This never surfaced because unit tests mock persistence and the governance test uses the manifest (structured) path; the new PostgreSQL/MinIO integration test exposed it.
- 2026-07-27 plaza MVP slice: `PrivateWorldRevisionPayload` (and the owned-revision SQL, including `findRevisionByHash`) now projects `visibility` plus the latest Publication Review (`reviewId`, `reviewStatus`, `reviewAttemptNo`, `reviewVersion`) through a LEFT JOIN LATERAL on the highest `attemptNo`, so the creator-facing list can distinguish automated safety state (`safetyStatus`) from Publication Review state without any admin-permission query. Player Web adds a "我的世界" panel under the custom-world view with state-driven submit/withdraw actions and CONFLICT translation; the review-state distinction criterion (line 37) still needs actionable validation output for failed automated checks, so it stays unchecked.

## Verification Notes

- Focused Java safety/service/controller tests, Fake LLM custom-world coverage, Web tests/build, API client typecheck, and static OpenAPI check pass locally.
- `CustomWorldUploadIntegrationTest` (PostgreSQL + MinIO Testcontainers + Fake LLM) passes (5 tests): a valid source is stored under a private random key (`custom-worlds/<account>/<uuid>/source`, PRIVATE) and statable in MinIO, turned into an immutable owner-private Revision usable for a Draft Adventure while another account cannot see it; unsupported content type is rejected (400); a duplicate source is refused (409); an account without the permission is denied (403); and stopping MinIO degrades the upload capability (`CAPABILITY_UNAVAILABLE`) while `/api/v1/adventures/options` still returns 200.
- `mvn -f apps/server-java/pom.xml verify` passes with the new test and the `V22` constraint fix; no regression.
- Responsive browser journey for the upload/validation/correction/private-play UI across the fixed viewports remains open (acceptance item left unchecked).

## Acceptance criteria

- [x] Upload and structured-entry flows enforce size, content type, ownership, and safe object handling before persistence.
- [x] MinIO failure degrades upload/custom-World capability without making the entire API unready.
- [x] Java creates a stable World and immutable Revision only through validated domain workflows; no browser-authored snapshot becomes authoritative directly.
- [ ] Automated checks report actionable validation and Safety Block outcomes without conflating them with Publication Review.
- [x] The creator can select a passing private Revision for a Draft Adventure while other Accounts cannot access it.
- [ ] An Adventure pins the selected Revision and remains unaffected by later creator edits, which create a new Revision.
- [ ] Player upload, validation, correction, and private-play flows are responsive and accessible at all fixed viewports.
- [x] PostgreSQL/MinIO integration and Fake LLM E2E cover success, invalid content, duplicate upload, object failure, ownership, and private play.

## Blocked by

- [Issue 03](03-versioned-reference-data-and-test-console.md)
- [Issue 11](11-move-player-web-to-apps-web.md)

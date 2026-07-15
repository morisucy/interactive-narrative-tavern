Status: ready-for-agent
Milestone: M2
User stories: US-28, US-29, US-32, US-44, US-54

# Create and privately use custom World Revisions

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Allow an eligible creator to submit custom World content through Java, store source assets and metadata, run automated parsing and safety/shape checks, create an immutable private World Revision, and use it in a new Adventure without waiting for public review. All generation still passes through Java Rules and the normal Attempt/Quota path.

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

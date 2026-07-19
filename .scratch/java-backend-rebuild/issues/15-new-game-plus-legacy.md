Status: ready-for-human
Milestone: M2
User stories: US-22, US-23, US-26, US-32, US-54

# Deliver New Game Plus through Adventure Legacy

## Implementation Notes

- Added immutable `AdventureLegacy` persistence with one predecessor and one successor, command/request fingerprints, cycle number, pinned source/target Rules versions, and explicit inherited attribute facts.
- `rules.newGamePlus` is an optional versioned World rule. A missing rule makes the Completed Adventure ineligible; `emberfall-v2` adds threshold, increment, cap, one-to-one cross-World attribute-source mapping, a pinned talent catalog, and target-owned talent-source mapping without changing the content hash of revision 1. Runtime derivation rejects attribute or talent mappings that resolve multiple source facts to one target fact.
- The successor command accepts only the target World Revision, Model Profile, and new Character identity. Java derives attributes from target initial values plus bounded source-rule bonuses and materializes versioned talent unlocks on the new Character; browser attributes and talents are not accepted.
- Creation locks the predecessor and target Revision in stable order, rechecks current Safety Blocks after locking, preserves the predecessor ledger, and creates a new Draft Adventure and Character. Opening remains a separate recoverable Generation Attempt.
- Command replay with the same fingerprint returns the original successor. A changed fingerprint, a second command, or any attempt to branch an existing predecessor returns a conflict.
- Adventure list/detail payloads expose a bounded, non-recursive Legacy context, including applied bonuses and talent unlocks. Eligibility projection includes current Safety Block state.
- Player Web stores only the pending setup command and owning Account id in `sessionStorage`, waits for authentication restoration before restoring or clearing it, clears mismatched identity state, reuses its command id across retry/refresh, and no longer calculates carry-over state in Zustand.
- Normal Gameplay completion passes the latest Completed Adventure into Endgame, so NG+ eligibility is available without a history reload. Completion, setup, and Character creation views reserve mobile bottom safe space so fixed navigation does not cover their primary actions.

## Verification Notes

- Full Java `mvn test` passed 138/138 against PostgreSQL 16/Testcontainers after V1-V20 migrated cleanly. `AdventureLegacyIntegrationTest` passed 3/3 and covers ownership/lifecycle eligibility, Safety Block eligibility projection, idempotency/fingerprint conflicts, immutable predecessor history, list/detail Legacy context, derived benefits/unlocks, and failed-then-recovered successor Opening.
- `AdventureRulesTest` passed 15/15, including explicit cross-World attribute mapping and rejection of many-to-one talent resolution; `OfficialWorldManifestValidatorTest` passed 2/2, `FlywaySchemaTest` passed 4/4, and `OpenApiContractTest` passed 2/2. Java main and test sources compile.
- Player Web Vitest passed 12/12, including cross-Account Legacy command rejection, and the production build passed. API client typecheck and static OpenAPI drift checks pass; the Java OpenAPI document and generated TypeScript schema include the Legacy contract.
- Responsive browser acceptance used bounded local API responses and no persistent business data. At 1440x900 the Completed Adventure exposes the eligible NG+ action without overflow. At 390x844 the flow reaches Legacy setup, shows the server-owned Character banner, creates a successor, renders the first Opening failure, retries it, and enters the ACTIVE Adventure without horizontal overflow. The tablet pass used a calibrated 767x1024 CSS viewport (1 px browser rounding from the 768x1024 target); completion actions remained above fixed navigation without overflow.
- Browser acceptance found and fixed the fixed-bottom-navigation overlap that made the mobile setup CTA visible but not clickable. The new mobile bottom safe space also covers Character creation and completion actions.
- The maintained four-viewport Playwright gate now exists (`tests/e2e/player-journey.spec.ts`, run via `npm run test:e2e:player`) and drives the Java-owned journey to a Completed Adventure (endgame view) at 360x800/390x844/768x1024/1440x900; it passed repeatedly during the Issue 10 cutover rehearsals. This supersedes the earlier "no Playwright dependency" note.
- Server-owned NG+/Legacy behavior is covered on PostgreSQL 16 Testcontainers by `AdventureLegacyIntegrationTest` (3/3, re-verified in this session's `mvn verify`): ownership/lifecycle eligibility, Safety-Block eligibility projection, idempotency/fingerprint conflicts, immutable predecessor history, derived benefits/talent unlocks, and failed-then-recovered successor Opening.
- Honest remaining follow-up: a browser E2E that drives completion to successor creation through the UI requires a Completed Adventure on an NG+-enabled World Revision (e.g. `emberfall-v2`), because the default journey world is intentionally NG+-ineligible. That completion-to-NG+ UI scenario is therefore not yet automated in the maintained journey and is left explicitly open rather than represented as done.

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Replace browser cycle state with a server-owned Legacy relationship. Starting New Game Plus from a Completed Adventure creates a new Draft Adventure and new Character, derives only versioned allowed benefits through Java Rules, and preserves the predecessor Adventure and Turn ledger unchanged.

## Acceptance criteria

- [x] Only an owned Completed Adventure eligible under its pinned Rules can start New Game Plus.
- [x] Starting creates a new Adventure id and Character id and records an immutable predecessor Legacy relationship.
- [x] Derived benefits are calculated by versioned Java Rules and stored as explicit facts; browser payloads cannot supply authoritative carry-over state.
- [x] The predecessor remains Completed, readable, and unchanged and cannot receive new Player Intent.
- [x] Repeating the same New Game Plus command is idempotent and cannot create duplicate successor Adventures.
- [x] List/detail APIs expose predecessor/successor context without treating the same Character as reused.
- [x] Player completion and New Game Plus setup flows work on phone, tablet, and desktop.
- [x] Tests cover eligibility, idempotency, rule-versioned benefits, ownership, blocked World Revision, and successor opening failure/recovery.

## Blocked by

- [Issue 06](06-authoritative-adventure-rules.md)
- [Issue 11](11-move-player-web-to-apps-web.md)

# Interactive Narrative Tavern Backend Integration Design

## Goal

Turn the current frontend-heavy prototype into a locally deployable full-stack application inside the existing repository, without rewriting the UI flow. The first productionizable milestone is persistent user-owned sessions and save data backed by PostgreSQL and exposed through a thin NestJS API.

## Current context

The repository already contains:

- a working React + Vite frontend under `src/`
- a local-persisted Zustand game store in `src/store/useGameStore.ts`
- direct browser-side model access in `src/services/llmService.ts`
- a NestJS skeleton under `apps/api/`
- a Prisma schema with user, world, character, session, turn, and ops tables in `prisma/schema.prisma`
- Docker-backed local infra and one canonical stack config

The biggest missing piece is not schema design. It is the application boundary between the frontend state machine and the database-backed backend flow.

## Product boundary

The frontend remains responsible for:

- page rendering
- player interaction flow
- local transient UI state
- composing the current game input

The backend becomes responsible for:

- persistent identity
- session creation and session ownership
- turn persistence
- save list and save resume
- world/template normalization
- future LLM routing and server-side validation

This keeps the current frontend strengths while moving long-lived data and security-sensitive logic out of the browser.

## Chosen architecture

The project will continue as one repository with two applications and several shared services:

- `web`: the existing React client at the repository root
- `api`: the NestJS service under `apps/api`
- `postgres`: primary relational datastore
- `redis`: cache and future async state
- `minio`: file/object storage
- `pgadmin`: database inspection only

The backend stack remains:

- NestJS for API modules
- Prisma for schema and DB access
- PostgreSQL for persistence
- Swagger/OpenAPI to be added for API documentation
- JWT auth to be introduced after the first persistence milestone

## Recommended delivery strategy

Do not replace the whole frontend state model in one pass. Deliver in narrow slices.

### Phase 1: session persistence baseline

Build the smallest useful backend loop:

- create or bootstrap a local player identity
- create a character and game session
- persist the opening state
- append and read turns
- list prior saves
- resume a saved session

This phase intentionally keeps the frontend gameplay renderer and local interaction model intact. It only changes where durable state lives.

### Phase 2: world and asset ownership

Add:

- preset world read APIs
- custom world upload records
- asset upload to MinIO
- parse job placeholders

### Phase 3: server-side LLM routing

Move model calls behind the backend:

- frontend stops calling providers directly
- backend stores request and response logs
- provider routing becomes centrally configurable

### Phase 4: auth hardening and operations

Add:

- real auth flow
- role boundaries
- audit logs
- ops-console data from real app activity

## Phase 1 domain model mapping

The existing frontend store already tells us what must persist first:

- `setup`
- `attributes`
- `talents`
- `history`
- `roundCount`
- `finalTitle`
- `finalComment`
- `pendingOptions`
- `pendingEvent`
- `customWorldConfig`
- `adventureHistory`

These map cleanly into the existing Prisma models:

- `User`
- `PlayerProfile`
- `WorldTemplate`
- `Character`
- `GameSession`
- `GameTurn`

### Persistence mapping

Frontend `setup` becomes:

- `Character.name`
- `Character.className`
- `Character.bio`
- `Character.age`
- `Character.gender`
- `Character.personality`
- `Character.origin`

Frontend `attributes` and `talents` become:

- `Character.attributesJson`
- `Character.talentsJson`
- `GameSession.currentAttributesJson`

Frontend session-level runtime state becomes:

- `GameSession.pendingOptionsJson`
- `GameSession.pendingEvent`
- `GameSession.roundCount`
- `GameSession.finalTitle`
- `GameSession.finalComment`
- `GameSession.status`

Frontend `history` becomes one `GameTurn` row per assistant response step, with the triggering user action recorded on the same turn.

## API design for phase 1

Phase 1 should add a focused session API rather than a full admin-grade backend.

### Identity bootstrap

Short-term local-first approach:

- create a development bootstrap endpoint that ensures one local default user exists
- the frontend stores the returned `userId`
- ownership checks rely on this `userId`

This is not the final auth design, but it is the fastest safe bridge from a frontend-only prototype to user-owned persistence.

### Session endpoints

Recommended first endpoints:

- `POST /api/dev/bootstrap-user`
- `GET /api/users/:userId/saves`
- `POST /api/sessions`
- `GET /api/sessions/:sessionId`
- `POST /api/sessions/:sessionId/turns`
- `POST /api/sessions/:sessionId/finalize`
- `DELETE /api/sessions/:sessionId`

The frontend should stop reading durable save data from local-only `adventureHistory` once these endpoints exist.

## Frontend integration strategy

Do not replace Zustand. Re-scope it.

Zustand should continue to manage:

- current screen
- current loading state
- in-progress player edits
- locally selected options before submit

Zustand should stop being the source of truth for:

- save history
- persisted turns
- finalized session state
- player-owned historical sessions

The migration path is:

1. keep existing store shape
2. add async actions for backend save and load
3. map backend payloads into the existing store shape
4. gradually reduce local durable persistence to only fallback cache

## Error handling

Phase 1 should explicitly support:

- missing session
- session ownership mismatch
- invalid resume state
- duplicate finalization
- malformed turn payload
- database write failure

The API should return predictable JSON errors with stable `code` values so the frontend can show useful messages.

## Testing strategy

Phase 1 needs:

- API-level tests for create session, append turn, list saves, load save
- Prisma-backed integration tests against a local test database
- one frontend smoke path proving create session -> add turn -> refresh -> resume still works

The tests do not need to cover real LLM calls yet because phase 1 persists only the current frontend-generated narrative state.

## Deferred items

These are intentionally out of scope for phase 1:

- full JWT auth
- refresh token flow
- backend-side prompt orchestration
- async world parsing workers
- billing and quota enforcement
- live deployment control from ops-console

## Decision

Proceed with a local-first phase 1 implementation that introduces a thin persistence API inside the current repo. The first milestone is successful backend-backed save creation, save listing, turn append, and save resume without changing the visible gameplay design.

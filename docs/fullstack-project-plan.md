# Interactive Narrative Tavern Fullstack Plan

## 1. Current state

The current project is a frontend-only prototype:

- React + TypeScript + Vite
- Zustand for game state
- `persist` stores progress in browser local storage
- Frontend calls LLM providers directly
- No user system
- No backend API
- No database persistence
- No operational boundaries for cost, security, or audit

This is good for rapid prototyping, but it is not enough for a production game service.

### 1.1 What is concretely missing today

If we treat this as a serious local-deployable project, the current repo is still missing these critical parts:

- no backend application code at all
- no database schema or migration system
- no local `docker-compose.yml` or equivalent service orchestration
- no `.env.example` for frontend or backend
- no local bootstrap script for database seed and preset worlds
- no auth flow, token flow, or protected API boundary
- no API contract between frontend and backend
- no server-side LLM routing or request validation
- no file upload pipeline for custom worlds
- no queue or worker process for async parsing jobs
- no structured logging, audit logging, or metrics collection
- no test strategy for API, DB, or integration flows
- no deployment packaging for API service

### 1.2 Technical risks in the current frontend

The current frontend implementation also contains design choices that block a proper local deployment model:

- vendor API keys can be passed from frontend config
- LLM requests are made directly from browser code
- Vite proxy currently points `/api` to Ollama and `/lmstudio` to a hard-coded LAN address
- save data is persisted only through Zustand local persistence
- no stable backend-origin session id or optimistic concurrency control
- no separation between user identity, character identity, and save-slot identity

For a real local deployment, these must all be replaced or isolated.

## 2. Target product shape

Build the project into a complete online narrative game platform with:

- user accounts
- cloud save
- multi-device sync
- story session persistence
- world configuration management
- LLM request orchestration on the server
- usage and billing control
- content moderation and audit logging
- admin operations and analytics

### 2.1 Local deployment first goal

The first serious target is not "internet scale". It is:

- one developer machine or one LAN server
- full stack runnable with one command set
- frontend, backend, database, cache, and model router all connected
- usable by a small number of local users
- data persists after restart
- save import/export and admin inspection are available

This local-first goal is the correct design baseline for the current stage.

## 3. Recommended architecture

### Frontend

Keep the current frontend as the player client:

- React app for gameplay
- call backend APIs instead of calling model vendors directly
- keep only UI state and short-lived interaction state in browser

### Backend

Add a dedicated backend service. Recommended stack:

- Option A: `Node.js + NestJS + Prisma`
- Option B: `Java Spring Boot + MyBatis/JPA`

For this project, `NestJS + Prisma` is the faster fit because the current app is TypeScript-based and the data model is content-heavy rather than strongly transaction-heavy.

### Storage

- Primary database: PostgreSQL
- Cache / queue / rate limiting: Redis
- Object storage: S3 compatible storage for uploaded world files, images, export archives

### Local deployment topology

For the first real deployable version, run these services locally:

- `web`: current React frontend
- `api`: NestJS backend
- `worker`: async job worker sharing backend codebase
- `postgres`: primary relational database
- `redis`: cache, queue, rate limiter
- `minio`: local object storage
- `ollama` or `lmstudio-gateway`: local/default model route

Recommended access pattern:

- browser -> `web`
- `web` -> `api`
- `api` -> `postgres`
- `api` -> `redis`
- `api` -> `minio`
- `api` -> `ollama` or cloud model provider
- `worker` -> `redis`, `postgres`, `minio`

## 4. Why PostgreSQL

PostgreSQL is the best default choice here.

Reasons:

- supports relational data well: users, sessions, chapters, messages, choices
- supports JSONB well: LLM raw response, attribute snapshots, world config snapshots
- good for analytics and filtering later
- mature ecosystem with Prisma and NestJS
- easier to evolve than MySQL for mixed structured + semi-structured story data

When not to choose MongoDB:

- your core data has strong relationships
- you need session consistency and replayability
- you will likely need reporting, filtering, admin tools, and audit history

## 5. Gap analysis for a serious local deployment

To become a real local-deployable project, the repo needs more than backend code. It needs complete runtime boundaries.

### 5.1 Missing runtime assets

- `apps/web` or equivalent isolated frontend package
- `apps/api` backend package
- `apps/worker` background job package
- `infra/docker-compose.yml`
- `infra/env/*.example`
- `infra/initdb/seed.sql` or programmatic seed runner
- `prisma/` or migration directory
- `scripts/dev-up`, `scripts/dev-down`, `scripts/dev-seed`

### 5.2 Missing product capabilities

- registration / login / logout / guest upgrade
- save-slot ownership
- local admin account bootstrap
- preset world management
- custom world moderation workflow
- user quota enforcement
- retry handling for malformed LLM output
- session replay and debug inspection
- export and backup strategy

### 5.3 Missing engineering safeguards

- API DTO validation
- rate limiting
- request tracing ids
- structured JSON logs
- DB transaction boundary for turn persistence
- dead-letter strategy for failed parse jobs
- seed data versioning
- health checks for every runtime service

### 5.4 Missing local operability

- one command to start all dependencies
- one command to apply migrations
- one command to seed default data
- one command to create the first admin
- admin UI or admin API instructions
- local backup and restore instructions

## 6. Core business flow

### Player flow

1. User registers or logs in.
2. User creates a character.
3. User chooses a preset world or uploads a custom world seed.
4. Frontend submits a new game session request to backend.
5. Backend creates session, stores setup snapshot, and asks LLM for opening.
6. Backend stores opening narrative and options.
7. Frontend displays current turn state from backend response.
8. User chooses an option or enters free text.
9. Frontend sends action to backend.
10. Backend loads current session state, builds prompt, calls LLM, validates response, stores turn result.
11. Backend returns latest story fragment, attribute changes, pending options, and session status.
12. On ending, backend stores final result and marks session finished.

### Admin flow

1. Review users and sessions.
2. Review token cost and model usage.
3. Review custom world uploads.
4. Review abnormal sessions and failed LLM responses.
5. Manage world templates, prompt versions, and model routing rules.

## 7. Suggested domain modules

Split backend into these modules:

- `auth`
- `users`
- `characters`
- `worlds`
- `game-sessions`
- `game-turns`
- `llm-gateway`
- `prompt-templates`
- `billing-usage`
- `moderation`
- `admin`
- `ops-audit`
- `ops-console`

## 7.1 Release and deployment console

Do not embed deployment management into `pgAdmin`.

Use `pgAdmin` only for database administration.

Create a separate `ops console` for:

- one-click deploy
- repository commit history
- pipeline build status
- build duration
- release versions
- rollback and deployment audit

Suggested persistence tables for this console:

- `deployment_targets`
- `pipeline_runs`
- `release_versions`
- `deployment_records`

Recommended flow:

1. frontend admin page triggers deploy
2. backend `ops-console` module triggers Jenkins or internal deploy job
3. backend stores pipeline and deployment records
4. frontend shows live and historical release data

## 8. User system design

The user system is not an auxiliary feature. It is the backbone of the product.

Everything below depends on user identity:

- ownership of save data
- multi-device sync
- usage quota
- premium model access
- custom world ownership
- moderation and ban control
- admin traceability

### 7.1 Identity layers

The product should distinguish these concepts clearly:

- `account`: login identity
- `player profile`: display identity and preferences
- `character`: in-world role data
- `session`: one run / one playthrough
- `turn`: one player action plus one narrative result

Recommended relationship:

- one `user` can have one `player_profile`
- one `user` can create many `characters`
- one `character` can have many `game_sessions`
- one `game_session` can have many `game_turns`

### 7.2 Login modes

Recommended rollout:

- phase 1: email login or magic-link login
- optional phase 1.5: guest mode with forced bind on cross-device sync
- phase 2: OAuth login such as Google / GitHub / Apple if product needs faster signup

Recommended rule:

- guest accounts can play, but with limited saves and no custom world sharing
- registered users can sync saves across devices
- premium users can unlock stronger models, longer histories, and more session slots

### 7.3 User roles

Recommended roles:

- `guest`
- `user`
- `premium`
- `moderator`
- `admin`

Recommended account statuses:

- `active`
- `disabled`
- `banned`
- `pending_verification`

### 7.4 Quota and entitlement

Do not hard-code user capability in the frontend.

The backend should decide:

- daily turn limit
- max active sessions
- max characters
- custom world upload ability
- export ability
- which model providers the user may use
- max context length and max generation length

## 9. Local deployment service design

### 9.1 Recommended repo shape

To support local deployment cleanly, reshape the project into a small monorepo:

```text
interactive-narrative-tavern/
  apps/
    web/
    api/
    worker/
  packages/
    shared-types/
    prompt-engine/
    config/
  infra/
    docker-compose.yml
    env/
      web.env.example
      api.env.example
      worker.env.example
    initdb/
  docs/
  scripts/
```

This is better than mixing backend into the current frontend root because:

- runtime responsibilities stay clear
- frontend and backend can evolve independently
- shared types can be versioned
- local deployment scripts become predictable

### 9.2 Local runtime responsibilities

`web`

- serves gameplay UI
- handles auth UI and API token storage
- renders session history from backend data

`api`

- exposes REST APIs
- validates auth and quota
- orchestrates prompts and model calls
- persists all session changes

`worker`

- parses custom-world uploads
- runs moderation / summarization jobs
- rebuilds analytics snapshots if needed

`postgres`

- source of truth for users, characters, sessions, turns

`redis`

- job queue
- short-lived cache
- rate limit state

`minio`

- uploaded files
- exported story archives
- optional generated media

### 9.3 Local deployment modes

Recommended three local modes:

- `mode A`: fully local model using Ollama
- `mode B`: local app + cloud model provider
- `mode C`: hybrid local app + LAN LM Studio gateway

For stability, `mode A` should be the default documented mode.

### 9.4 Local environment variables

Minimum required variables:

`web`

- `VITE_API_BASE_URL`
- `VITE_APP_NAME`

`api`

- `PORT`
- `DATABASE_URL`
- `REDIS_URL`
- `S3_ENDPOINT`
- `S3_ACCESS_KEY`
- `S3_SECRET_KEY`
- `S3_BUCKET`
- `JWT_SECRET`
- `JWT_REFRESH_SECRET`
- `DEFAULT_ADMIN_EMAIL`
- `DEFAULT_ADMIN_PASSWORD`
- `MODEL_ROUTE_MODE`
- `OLLAMA_BASE_URL`
- `OPENAI_API_KEY` or `DEEPSEEK_API_KEY` if cloud route is enabled

`worker`

- `DATABASE_URL`
- `REDIS_URL`
- `S3_ENDPOINT`
- `S3_ACCESS_KEY`
- `S3_SECRET_KEY`

### 9.5 Local bootstrap sequence

The local deployment should support this deterministic setup flow:

1. copy env examples
2. start infra services
3. run DB migrations
4. seed preset worlds and prompt templates
5. create default admin
6. start API and worker
7. start web
8. run smoke check

### 9.6 Local backup and restore

Even for local deployment, define this early:

- PostgreSQL dump for relational data
- object storage export for uploaded worlds and archives
- optional JSON export per session for user portability

This matters because story projects are content-heavy and users care about preserving saves.

## 10. Database model

Recommended first version of the schema:

### `users`

- `id`
- `email` or `phone`
- `nickname`
- `password_hash`
- `role`
- `status`
- `register_source`
- `email_verified_at`
- `banned_reason`
- `created_at`
- `last_login_at`

### `player_profiles`

- `id`
- `user_id`
- `display_name`
- `avatar_url`
- `preferences_json`
- `locale`
- `timezone`
- `created_at`
- `updated_at`

### `user_auth_providers`

- `id`
- `user_id`
- `provider`
- `provider_user_id`
- `provider_meta_json`
- `created_at`

### `user_quotas`

- `id`
- `user_id`
- `plan_code`
- `daily_turn_limit`
- `daily_token_limit`
- `max_character_count`
- `max_active_session_count`
- `can_upload_custom_world`
- `can_use_premium_models`
- `effective_from`
- `effective_to`

### `user_usage_daily`

- `id`
- `user_id`
- `usage_date`
- `turn_count`
- `prompt_tokens`
- `completion_tokens`
- `image_upload_count`
- `custom_world_parse_count`
- `created_at`
- `updated_at`

### `world_templates`

- `id`
- `type` (`preset` / `custom`)
- `name`
- `theme`
- `source_text`
- `config_json`
- `created_by`
- `status`
- `visibility` (`private` / `unlisted` / `public` / `official`)
- `version_no`
- `moderation_status`
- `published_at`
- `created_at`

### `characters`

- `id`
- `user_id`
- `world_template_id`
- `name`
- `class_name`
- `bio`
- `age`
- `gender`
- `personality`
- `origin`
- `attributes_json`
- `talents_json`
- `world_snapshot_json`
- `is_archived`
- `created_at`
- `updated_at`

### `game_sessions`

- `id`
- `user_id`
- `character_id`
- `world_template_id`
- `status` (`active` / `finished` / `abandoned`)
- `round_count`
- `current_attributes_json`
- `pending_options_json`
- `pending_event`
- `final_title`
- `final_comment`
- `last_checkpoint_turn_no`
- `session_summary`
- `llm_provider`
- `llm_model_name`
- `started_at`
- `ended_at`
- `updated_at`

### `game_turns`

- `id`
- `session_id`
- `turn_no`
- `user_action_type` (`option` / `free_text`)
- `user_action_text`
- `story_text`
- `random_event_json`
- `score_changes_json`
- `breakthrough_flags_json`
- `options_json`
- `attributes_before_json`
- `attributes_after_json`
- `request_trace_id`
- `raw_llm_response_json`
- `prompt_version`
- `created_at`

### `llm_request_logs`

- `id`
- `session_id`
- `turn_id`
- `provider`
- `model_name`
- `request_payload_json`
- `response_payload_json`
- `prompt_tokens`
- `completion_tokens`
- `latency_ms`
- `status`
- `error_message`
- `created_at`

### `custom_world_uploads`

- `id`
- `user_id`
- `source_file_url`
- `source_text`
- `parsed_world_json`
- `status`
- `moderation_status`
- `failure_reason`
- `created_at`

### `moderation_cases`

- `id`
- `user_id`
- `target_type`
- `target_id`
- `reason_code`
- `status`
- `reviewer_id`
- `review_note`
- `created_at`
- `updated_at`

### `audit_logs`

- `id`
- `operator_user_id`
- `action`
- `target_type`
- `target_id`
- `request_id`
- `detail_json`
- `created_at`

## 11. User-centered ER view

```text
users
  └─1:1─ player_profiles
  └─1:n─ user_auth_providers
  └─1:n─ user_quotas
  └─1:n─ user_usage_daily
  └─1:n─ characters
         └─n:1─ world_templates
         └─1:n─ game_sessions
                └─1:n─ game_turns
                └─1:n─ llm_request_logs
  └─1:n─ custom_world_uploads
  └─1:n─ moderation_cases
  └─1:n─ audit_logs
```

The most important product rule is:

- `user` owns the account
- `character` is a reusable role definition
- `session` is the real save slot
- `turn` is the real replay record

## 12. API design

Recommended first batch of APIs:

### Auth

- `POST /api/auth/register`
- `POST /api/auth/login`
- `POST /api/auth/guest-login`
- `POST /api/auth/logout`
- `GET /api/auth/me`
- `POST /api/auth/bind-email`
- `POST /api/auth/refresh`

### Worlds

- `GET /api/worlds`
- `GET /api/worlds/:id`
- `POST /api/worlds/custom/parse`
- `POST /api/worlds/custom/upload`

### Characters

- `POST /api/characters`
- `GET /api/characters`
- `GET /api/characters/:id`
- `PATCH /api/characters/:id`
- `POST /api/characters/:id/archive`

### Sessions

- `POST /api/sessions`
- `GET /api/sessions`
- `GET /api/sessions/:id`
- `POST /api/sessions/:id/opening`
- `POST /api/sessions/:id/turns`
- `POST /api/sessions/:id/end`
- `POST /api/sessions/:id/archive`
- `POST /api/sessions/:id/restore`

### Admin

- `GET /api/admin/users`
- `GET /api/admin/sessions`
- `GET /api/admin/llm-usage`
- `GET /api/admin/world-uploads`

### Local-only operational APIs

For a local deployment, these admin or ops endpoints are also useful:

- `GET /api/health`
- `GET /api/ready`
- `POST /api/admin/bootstrap`
- `POST /api/admin/seed/preset-worlds`
- `POST /api/admin/seed/prompt-templates`
- `GET /api/admin/system/config`

## 13. Key request and response shapes

These are the most important APIs to standardize first.

### 11.1 `POST /api/auth/login`

Request:

```json
{
  "email": "user@example.com",
  "password": "plaintext-or-otp"
}
```

Response:

```json
{
  "accessToken": "jwt",
  "refreshToken": "refresh-token",
  "user": {
    "id": "u_123",
    "role": "user",
    "status": "active",
    "nickname": "Drifter"
  },
  "quota": {
    "dailyTurnLimit": 200,
    "canUploadCustomWorld": true,
    "canUsePremiumModels": false
  }
}
```

### 11.2 `POST /api/characters`

Request:

```json
{
  "worldTemplateId": "w_123",
  "name": "Aren",
  "className": "Ranger",
  "bio": "Raised near a ruined watchtower.",
  "age": "24",
  "gender": "female",
  "personality": "calm",
  "origin": "frontier",
  "attributes": [
    { "id": "survival", "value": 4 },
    { "id": "wit", "value": 3 }
  ],
  "talents": ["keen_eye", "silent_step"]
}
```

### 11.3 `POST /api/sessions`

Request:

```json
{
  "characterId": "c_123",
  "worldTemplateId": "w_123",
  "providerPreference": "deepseek",
  "modelPreference": "deepseek-v4-flash"
}
```

Response:

```json
{
  "sessionId": "s_123",
  "status": "active",
  "roundCount": 0,
  "currentAttributes": [
    { "id": "survival", "value": 4 },
    { "id": "wit", "value": 3 }
  ]
}
```

### 11.4 `POST /api/sessions/:id/opening`

Response:

```json
{
  "sessionId": "s_123",
  "turnNo": 0,
  "storyText": "opening narrative",
  "pendingEvent": "",
  "pendingOptions": [
    { "text": "Inspect the tower", "impact": {} },
    { "text": "Call into the fog", "impact": {} }
  ],
  "status": "active"
}
```

### 11.5 `POST /api/sessions/:id/turns`

Request:

```json
{
  "actionType": "option",
  "actionText": "Inspect the tower"
}
```

Response:

```json
{
  "sessionId": "s_123",
  "turnNo": 4,
  "storyText": "turn result narrative",
  "randomEvent": {
    "triggered": true,
    "eventDesc": "A hidden trap clicks underfoot."
  },
  "scoreChanges": {
    "survival": -1
  },
  "currentAttributes": [
    { "id": "survival", "value": 3 },
    { "id": "wit", "value": 3 }
  ],
  "pendingOptions": [
    { "text": "Leap back", "impact": {} },
    { "text": "[Keen Eye] Search for the trigger", "impact": {} }
  ],
  "status": "active"
}
```

## 14. LLM service design

Move all model access to backend.

Do not keep vendor API keys in the frontend.

Backend responsibilities:

- unify Ollama / LM Studio / DeepSeek / OpenAI style providers
- store prompt templates by version
- validate model output
- retry or downgrade on malformed JSON
- record token cost and latency
- apply rate limiting and abuse controls

Recommended strategy:

- frontend only sends game intent and session id
- backend reconstructs prompt from DB state
- backend saves both normalized turn result and raw response

### 14.1 Local model routing strategy

For local deployment, model routing should be explicit and configurable:

- default route: Ollama local model
- optional route: LM Studio gateway
- fallback route: cloud provider

Recommended backend policy:

- `opening` can use a cheaper/faster model
- `turn` uses the main narrative model
- `ending` can use a richer summarization-capable model
- `custom-world-parse` should use a structured-output friendly model

### 14.2 Why browser-direct model access must be removed

The current Vite proxy model is suitable only for prototype development.

It breaks a serious local deployment because:

- the browser still controls request shape
- secret management is weak
- quotas cannot be enforced centrally
- request logs are fragmented
- local LAN routes such as the current LM Studio IP are brittle
- replay/debug becomes difficult

Server-side generation pipeline:

1. load session, character, world snapshot, recent turns
2. load prompt template by version
3. enforce quota and model entitlement
4. build final prompt
5. call provider
6. validate JSON structure
7. persist turn and usage log in one transaction
8. update session snapshot
9. return normalized response to frontend

Recommended safety rules:

- never trust frontend-provided attributes as source of truth
- never trust frontend-provided turn number for concurrency control
- use session status plus latest turn number from DB
- keep raw provider response for replay and debugging

## 15. State persistence strategy

Current approach:

- browser local storage only

Target approach:

- backend is source of truth
- frontend local storage only stores:
  - access token or session token
  - UI preferences
  - temporary unsent draft input

Do not treat frontend Zustand as authoritative game persistence after backend is added.

Recommended split:

- backend truth: session progress, turn history, model usage, quota
- frontend cache: current screen state, input draft, panel visibility, theme choice

### 15.1 Local persistence migration note

For the local deployable version:

- existing browser save data may be importable once
- afterwards, browser local persistence should be treated as cache only
- backend session data should survive browser reset and machine reboot

## 16. Permission and product policy design

The backend should use policy checks before every sensitive action.

Examples:

- guest cannot create more than 1 active session
- guest cannot upload custom world files
- free user can use only low-cost models
- premium user can unlock long-context model routes
- banned user cannot create turns or worlds
- moderator can review worlds but cannot change billing
- admin can change roles and moderation outcomes

## 17. Security concerns to fix

The current frontend directly exposes model configuration and can expose provider secrets. This must be removed before release.

Must-have controls:

- API keys only on server
- JWT or session cookie auth
- rate limiting
- request size limits
- upload validation
- prompt injection isolation for custom-world parsing
- audit log for admin actions
- sensitive content moderation pipeline

Additional backend safeguards:

- idempotency key for turn submission if needed
- optimistic locking or version check for session updates
- anti-duplicate submit protection
- background dead-letter handling for parse failures

Local deployment specific safeguards:

- do not hard-code LAN model endpoints in committed source
- do not commit real API keys into frontend config
- restrict admin bootstrap to first-run only
- add CORS allowlist even for local network use
- support service health checks before frontend connects

## 18. Deployment shape

Recommended production layout:

- `web`: React static site served by Nginx or Vercel
- `api`: NestJS service in Docker
- `db`: PostgreSQL
- `cache`: Redis
- `storage`: MinIO / S3
- `worker`: background jobs for parsing, summarization, moderation, analytics

Recommended environments:

- local: web + api + postgres + redis via docker compose
- staging: shared test environment with mock or low-cost model routes
- production: isolated managed DB, managed storage, monitored queues

### 18.1 Recommended local docker compose stack

The first deployable local stack should include:

- `postgres:16`
- `redis:7`
- `minio`
- `api`
- `worker`
- `web`

Optional:

- `ollama`
- `pgadmin`
- `mailpit` for email login testing

### 18.2 Local health checks

Every local service should expose a health check:

- `web`: basic HTTP reachability
- `api`: `/api/health`
- `postgres`: connection probe
- `redis`: ping
- `minio`: bucket availability
- `worker`: queue consumer heartbeat

### 18.3 Local acceptance standard

The project should not be called "locally deployable" until this checklist passes:

- fresh machine can start infra without manual DB editing
- frontend can log in with seeded admin or test user
- preset world can create character and open session
- one full turn can be submitted and persisted
- browser restart can recover same session from backend
- custom world upload can at least enter queued state
- logs are readable enough to debug failures

## 19. Development phases

### Phase 1: Backend foundation

- create backend project
- connect PostgreSQL
- build auth
- build session CRUD
- move LLM calls to backend

### Phase 2: Replace local persistence

- save character/session/turn data to DB
- load history from backend
- keep frontend store as view cache only

### Phase 3: Custom world pipeline

- file upload
- parse queue
- moderation
- admin review

### Phase 4: Operations and growth

- metrics dashboard
- token cost control
- prompt versioning
- model routing
- payment or quota system

## 20. Detailed execution roadmap

### Milestone A: Account and identity

- create `users`, `player_profiles`, `user_quotas`
- implement login and token refresh
- add frontend auth context
- add guarded routes and auth-aware API client

### Milestone B: Characters and saves

- create `characters`, `game_sessions`, `game_turns`
- implement create character, list characters, create session, session detail
- migrate setup/history views to backend APIs

### Milestone C: Server-side generation

- implement provider abstraction
- move opening, turn, ending generation to server
- persist usage logs and quota checks
- remove provider secret usage from frontend

### Milestone D: Custom world platform

- upload text/file pipeline
- async parsing worker
- moderation and publish status
- user-owned world library

### Milestone E: Operations

- admin dashboards
- moderation queue
- audit logs
- billing and usage controls

## 21. Local deployment MVP definition

For this repo, the first serious local MVP should include:

- local docker compose startup
- email or guest login
- one preset world
- character creation
- session creation
- opening generation from backend
- turn submission and persistence
- session resume after restart
- admin bootstrap and session inspection

Nice to have but not required for local MVP:

- premium plan logic
- public world marketplace
- social sharing
- payment integration

## 22. Minimal MVP to build first

If the goal is to get to a usable complete product quickly, build only this first:

- email login
- preset world play
- create character
- create session
- submit turn
- save turn history
- continue saved game
- end game
- basic admin session list

This avoids overbuilding the custom-world and moderation pipeline too early.

## 23. Local implementation checklist

Before writing feature code, create these project assets:

- backend workspace
- docker compose file
- env examples
- migration system
- seed runner
- shared DTO package
- API error format standard
- auth token strategy
- logging format
- smoke test script

## 24. Frontend migration plan for this repo

1. Extract frontend API layer from direct `llmService` calls.
2. Build backend service and DB schema.
3. Add auth and user identity.
4. Replace `adventureHistory` local persistence with backend sessions.
5. Replace direct opening/turn/ending generation with backend endpoints.
6. Add custom world parsing as server-side async task.
7. Add admin and observability.

Concrete frontend restructuring:

- keep `useGameStore` for view model and temporary UI state
- move network code from `src/services/llmService.ts` into backend-facing API clients
- add `authStore` or `sessionStore` for login state
- split local state into:
  - `auth`
  - `game-ui`
  - `remote-session-cache`

Frontend files most impacted:

- [`src/services/llmService.ts`](/Users/drago/Downloads/interactive-narrative-tavern/src/services/llmService.ts:1)
- [`src/store/useGameStore.ts`](/Users/drago/Downloads/interactive-narrative-tavern/src/store/useGameStore.ts:1)
- [`src/config.ts`](/Users/drago/Downloads/interactive-narrative-tavern/src/config.ts:1)
- [`vite.config.ts`](/Users/drago/Downloads/interactive-narrative-tavern/vite.config.ts:1)
- [`src/components/SetupView.tsx`](/Users/drago/Downloads/interactive-narrative-tavern/src/components/SetupView.tsx:1)

## 25. Concrete refactor mapping from current code

Current frontend store fields can map roughly like this:

- `setup` -> `characters` + `game_sessions` snapshot
- `attributes` -> `game_sessions.current_attributes_json`
- `talents` -> `characters.talents_json`
- `history` -> `game_turns`
- `adventureHistory` -> `game_sessions` list
- `pendingOptions` -> `game_sessions.pending_options_json`
- `finalTitle` / `finalComment` -> `game_sessions.final_title` / `final_comment`

Current frontend service functions should evolve like this:

- `generateOpening` -> `POST /api/sessions/:id/opening`
- `sendToLLM` -> `POST /api/sessions/:id/turns`
- `generateEnding` -> `POST /api/sessions/:id/end`
- `parseCustomWorld` -> `POST /api/worlds/custom/parse`

Recommended additional frontend mapping:

- current `modelConfig` -> server-side user preference plus allowed model policy
- current `customWorldConfig` -> `world_templates.config_json`
- current `sessionId` anti-stale logic -> backend `session version` or latest `turn_no`
- current `saveCurrentToHistory` -> session snapshot write on backend transaction

## 26. What is still missing after this design

Even after this plan, these artifacts still need to be authored before implementation is smooth:

- actual Prisma schema or SQL DDL
- DTO definitions and API error schema
- docker compose file
- backend folder scaffolding
- env example files
- seed data format for worlds and prompt templates
- smoke test flow for local full-stack startup
- admin bootstrap logic

## 27. Open decisions to settle before coding

These choices should be fixed early:

- login type: email password, email otp, or guest-first
- whether one character can have multiple sessions
- whether custom worlds are private by default
- whether premium plans exist in MVP
- whether turn regeneration is allowed
- whether users can edit character data after session start
- which provider is the default production model route

For local-first design, also settle these:

- whether local default auth is guest-first or email-first
- whether Ollama is bundled into compose or installed separately
- whether MinIO is required in MVP or deferred to local filesystem storage
- whether worker is a separate process in MVP or initially in-process

## 28. Final recommendation

If you want this project to become a real product, choose:

- frontend: keep current React app
- backend: NestJS
- database: PostgreSQL
- cache: Redis
- ORM: Prisma
- object storage: S3 compatible storage

This combination gives the best balance of:

- fast implementation
- strong structure
- easy future scaling
- good support for story + JSON mixed data

Short version:

- treat `users` as the root entity
- treat `game_sessions` as the save slot
- treat `game_turns` as the replay ledger
- keep model calls on the server
- use PostgreSQL as the main source of truth
- design the first serious version as a local-deployable stack, not as a browser toy

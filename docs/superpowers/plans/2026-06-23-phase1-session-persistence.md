# Phase 1 Session Persistence Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a thin backend persistence layer for local player bootstrap, session creation, turn append, save listing, and save resume, then wire the frontend store to use it for durable save data.

**Architecture:** Keep the current React gameplay flow and Zustand store shape, but move durable identity, session, and turn data into NestJS + Prisma. Use a temporary development bootstrap identity instead of full auth so we can validate the persistence contract before introducing JWT.

**Tech Stack:** React, Vite, Zustand, NestJS, Prisma, PostgreSQL, TypeScript

---

## Progress Update

**Last updated:** 2026-06-23

**Status:** Core implementation completed and verified. A follow-up database foundation pass has also been completed to support the next auth and admin phases.

**Completed outcomes:**

- development bootstrap user API is live
- Prisma-backed session create/read/list/append/finalize/delete is live
- frontend store is wired to backend persistence
- save list and resume flow are connected
- session persistence smoke test passes
- commercial auth / role / feature / quota / menu tables now exist in the database
- commercial seed accounts and baseline admin data now exist in the database
- local auth MVP is live
- frontend login shell is live
- session APIs now accept authenticated Bearer-token access

**Verified with:**

- `npm run build:api`
- `node apps/api/test/session-persistence.smoke.mjs`
- `node apps/api/test/commercial-foundation.smoke.mjs`

## File map

- Create: `apps/api/src/dev-users/dev-users.controller.ts`
- Create: `apps/api/src/dev-users/dev-users.module.ts`
- Create: `apps/api/src/game-sessions/dto/create-session.dto.ts`
- Create: `apps/api/src/game-sessions/dto/create-turn.dto.ts`
- Create: `apps/api/src/game-sessions/dto/finalize-session.dto.ts`
- Create: `apps/api/src/game-sessions/game-sessions.service.ts`
- Create: `src/services/apiClient.ts`
- Create: `src/services/sessionPersistence.ts`
- Modify: `apps/api/src/app.module.ts`
- Modify: `apps/api/src/game-sessions/game-sessions.controller.ts`
- Modify: `apps/api/src/users/users.controller.ts`
- Modify: `src/store/useGameStore.ts`
- Modify: `src/types/index.ts`
- Modify: `README.md`

### Task 1: Add development user bootstrap API

**Files:**
- Create: `apps/api/src/dev-users/dev-users.controller.ts`
- Create: `apps/api/src/dev-users/dev-users.module.ts`
- Modify: `apps/api/src/app.module.ts`
- Test: `manual API verification with curl`

- [x] **Step 1: Add the controller and module for local bootstrap**

```ts
import { Controller, Post } from '@nestjs/common';
import { PrismaService } from '../prisma/prisma.service';

@Controller('/api/dev')
export class DevUsersController {
  constructor(private readonly prisma: PrismaService) {}

  @Post('/bootstrap-user')
  async bootstrapUser() {
    const email = 'local-player@intavern.local';

    let user = await this.prisma.user.findUnique({ where: { email } });
    if (!user) {
      user = await this.prisma.user.create({
        data: {
          email,
          nickname: 'Local Player',
          registerSource: 'LOCAL',
          role: 'USER',
          status: 'ACTIVE',
          profile: {
            create: {
              displayName: 'Local Player'
            }
          }
        }
      });
    }

    return {
      userId: user.id,
      email: user.email,
      nickname: user.nickname
    };
  }
}
```

- [x] **Step 2: Register the module in the app**

```ts
imports: [
  PrismaModule,
  HealthModule,
  UsersModule,
  GameSessionsModule,
  OpsConsoleModule,
  DevUsersModule
]
```

- [x] **Step 3: Run the API and verify the endpoint**

Run: `curl -X POST http://127.0.0.1:3000/api/dev/bootstrap-user`
Expected: JSON containing a stable `userId`

- [x] **Step 4: Commit**

```bash
git add apps/api/src/dev-users apps/api/src/app.module.ts
git commit -m "feat: add development user bootstrap endpoint"
```

### Task 2: Add Prisma-backed session query and mutation service

**Files:**
- Create: `apps/api/src/game-sessions/dto/create-session.dto.ts`
- Create: `apps/api/src/game-sessions/dto/create-turn.dto.ts`
- Create: `apps/api/src/game-sessions/dto/finalize-session.dto.ts`
- Create: `apps/api/src/game-sessions/game-sessions.service.ts`
- Modify: `apps/api/src/game-sessions/game-sessions.controller.ts`
- Test: `manual API verification with curl`

- [x] **Step 1: Define DTOs matching the current frontend payload**

```ts
export interface CreateSessionDto {
  userId: string;
  setup: {
    playerName: string;
    playerClass: string;
    playerBio: string;
    worldType: string;
    age?: string;
    gender?: string;
    personality?: string;
    origin?: string;
  };
  attributes: Array<{ id: string; value: number }>;
  talents: string[];
  pendingOptions?: Array<{ text: string; impact?: Record<string, number> }>;
  pendingEvent?: string;
  customWorldConfig?: Record<string, unknown> | null;
}
```

- [x] **Step 2: Implement service methods for create, read, list, append turn, finalize, delete**

```ts
async createSession(dto: CreateSessionDto) {}
async listUserSessions(userId: string) {}
async getSession(sessionId: string) {}
async appendTurn(sessionId: string, dto: CreateTurnDto) {}
async finalizeSession(sessionId: string, dto: FinalizeSessionDto) {}
async deleteSession(sessionId: string) {}
```

The implementation should:

- ensure a `WorldTemplate` exists for the requested world type
- create a `Character`
- create a `GameSession`
- create an opening `GameTurn` when `storyText` is included
- update `GameSession.currentAttributesJson`, `pendingOptionsJson`, `pendingEvent`, `roundCount`, and final fields

- [x] **Step 3: Replace the placeholder controller with real endpoints**

```ts
@Get('/user/:userId')
listSessions(@Param('userId') userId: string) {}

@Get('/:sessionId')
getSession(@Param('sessionId') sessionId: string) {}

@Post()
createSession(@Body() body: CreateSessionDto) {}

@Post('/:sessionId/turns')
appendTurn(@Param('sessionId') sessionId: string, @Body() body: CreateTurnDto) {}

@Post('/:sessionId/finalize')
finalizeSession(@Param('sessionId') sessionId: string, @Body() body: FinalizeSessionDto) {}

@Delete('/:sessionId')
deleteSession(@Param('sessionId') sessionId: string) {}
```

- [x] **Step 4: Verify session CRUD by hand**

Run:

```bash
curl -X POST http://127.0.0.1:3000/api/sessions \
  -H 'Content-Type: application/json' \
  -d '{"userId":"<USER_ID>","setup":{"playerName":"Test","playerClass":"Scout","playerBio":"","worldType":"fantasy"},"attributes":[],"talents":[]}'
```

Expected: JSON with created `sessionId`, `characterId`, and persisted session state

- [x] **Step 5: Commit**

```bash
git add apps/api/src/game-sessions
git commit -m "feat: add prisma-backed session persistence api"
```

### Task 3: Expose save list through the users surface

**Files:**
- Modify: `apps/api/src/users/users.controller.ts`
- Modify: `apps/api/src/game-sessions/game-sessions.service.ts`
- Test: `manual API verification with curl`

- [x] **Step 1: Replace the placeholder `GET /api/users/me` response**

Return a minimal development payload:

```ts
{
  userId,
  email,
  nickname,
  profile: {
    displayName
  }
}
```

- [x] **Step 2: Add `GET /api/users/:userId/saves`**

The response should be a frontend-friendly list with:

- `sessionId`
- `characterName`
- `worldName`
- `updatedAt`
- `roundCount`
- `isFinished`
- `finalTitle`

- [x] **Step 3: Verify the list endpoint**

Run: `curl http://127.0.0.1:3000/api/users/<USER_ID>/saves`
Expected: array of saved sessions ordered by `updatedAt desc`

- [x] **Step 4: Commit**

```bash
git add apps/api/src/users apps/api/src/game-sessions
git commit -m "feat: expose saved session list on user api"
```

### Task 4: Add frontend API client and persistence adapter

**Files:**
- Create: `src/services/apiClient.ts`
- Create: `src/services/sessionPersistence.ts`
- Modify: `src/types/index.ts`
- Test: `manual browser verification`

- [x] **Step 1: Create a small fetch wrapper**

```ts
export async function apiRequest<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, {
    headers: {
      'Content-Type': 'application/json',
      ...(init?.headers || {})
    },
    ...init
  });

  if (!response.ok) {
    throw new Error(`API request failed: ${response.status}`);
  }

  return response.json() as Promise<T>;
}
```

- [x] **Step 2: Create session persistence helpers**

Helpers should include:

- `bootstrapLocalUser`
- `createPersistedSession`
- `appendPersistedTurn`
- `finalizePersistedSession`
- `listPersistedSaves`
- `loadPersistedSession`
- `deletePersistedSession`

- [x] **Step 3: Add frontend types for backend save payloads**

Add reusable types for:

- `PersistedUser`
- `PersistedSessionSummary`
- `PersistedSessionDetail`
- `PersistedTurnPayload`

- [x] **Step 4: Verify the helpers against the running API**

Expected: browser network requests resolve successfully against local endpoints

- [x] **Step 5: Commit**

```bash
git add src/services src/types/index.ts
git commit -m "feat: add frontend session persistence client"
```

### Task 5: Wire the Zustand store to backend saves

**Files:**
- Modify: `src/store/useGameStore.ts`
- Test: `manual browser verification`

- [x] **Step 1: Add persistent identity and backend session fields**

Add fields such as:

- `currentUserId`
- `persistedSessionId`
- `bootstrapUser`
- `createRemoteSession`
- `saveTurnToBackend`
- `loadSavesFromBackend`
- `resumeFromBackend`
- `deleteSaveFromBackend`

- [x] **Step 2: Keep the current store shape, but move save history source of truth**

`adventureHistory` should be filled from backend save list instead of only local persisted snapshots.

- [x] **Step 3: Map backend session detail back into the existing UI state**

When resuming:

- hydrate `setup`
- hydrate `attributes`
- hydrate `talents`
- hydrate `history`
- hydrate `pendingOptions`
- hydrate `pendingEvent`
- set `phase` to `playing` unless finalized

- [ ] **Step 4: Verify the main manual flow**

Current note:

- backend persistence flow is working and smoke-tested
- auth + capability flow is now working and smoke-tested
- session APIs are now driven by login identity instead of only development bootstrap identity
- browser-visible login/resume flow should still be rechecked in a dedicated UI verification pass

Manual browser flow:

1. open the app
2. start a session
3. save at least one turn
4. refresh the page
5. reopen save history
6. resume the saved session

Expected: the session still exists and resumes from backend data

- [x] **Step 5: Commit**

```bash
git add src/store/useGameStore.ts
git commit -m "feat: wire frontend game store to backend save api"
```

### Task 6: Update local development docs

**Files:**
- Modify: `README.md`
- Modify: `docs/api-local-setup.md`
- Test: `docs read-through`

- [x] **Step 1: Document the two development modes**

Document:

- frontend-only `npm run dev`
- full local persistence flow `npm run infra:up`, `npm run dev:api`, `npm run dev`

- [x] **Step 2: Document the temporary development identity model**

Make it explicit that phase 1 uses a local bootstrap user instead of final auth.

- [x] **Step 3: Re-read the docs for consistency**

Expected: no references to placeholder endpoints remain

- [x] **Step 4: Commit**

```bash
git add README.md docs/api-local-setup.md
git commit -m "docs: document phase 1 backend persistence workflow"
```

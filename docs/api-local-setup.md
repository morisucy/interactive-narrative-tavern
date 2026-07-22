# API Local Setup

> 历史资料：本文记录早期 NestJS/Prisma Phase 1，不是当前运行指南。当前产品后端、数据库迁移和本地启动入口均为 Java/Flyway，请使用仓库根 [README](../README.md)。不要按本文执行 `dev:api`、`prisma db push` 或 NestJS seed。

## What this adds

This repo now includes a backend phase-1 persistence layer under `apps/api` with:

- NestJS-style module layout
- Prisma service wiring
- health endpoints
- development bootstrap user endpoint
- local MVP auth endpoints
- Prisma-backed session persistence endpoints
- save list and session resume endpoints
- environment variable example file

## First-time setup

1. Start local infra:

```bash
bash scripts/dev-up.sh
```

2. Copy the API env file:

```bash
cp apps/api/.env.example apps/api/.env
```

3. Install backend dependencies:

```bash
npm install --prefix apps/api
```

4. Generate Prisma client:

```bash
npm run prisma:generate --prefix apps/api
```

5. Push schema to local PostgreSQL:

```bash
npm run prisma:push --prefix apps/api
```

6. Seed the commercial foundation data:

```bash
npm run seed:commercial --prefix apps/api
```

This step now writes:

- default admin / tester / user accounts
- role, permission, feature-flag, and quota baseline data
- admin menu definitions
- ops-console sample data

Default accounts:

- `admin@example.com` / `Admin123456!`
- `tester@example.com` / `Tester123456!`
- `user@example.com` / `User123456!`

7. Start the API:

```bash
npm run start:dev --prefix apps/api
```

## Recommended local development flow

Frontend-only UI work:

```bash
npm run dev
```

Frontend + backend persistence work:

```bash
npm run infra:up
npm run dev:api
npm run dev
```

## Health endpoints

- `GET http://localhost:3000/api/health`
- `GET http://localhost:3000/api/ready`

## Local auth MVP endpoints

- `POST http://localhost:3000/api/auth/login`
- `POST http://localhost:3000/api/auth/refresh`
- `POST http://localhost:3000/api/auth/logout`
- `GET http://localhost:3000/api/auth/me`

Current behavior:

- login uses the seeded local accounts from `seed:commercial`
- access token and refresh token are stored via the `AuthSession` table
- `GET /api/auth/me` returns a capability payload including roles, permissions, feature flags, quota, and visible admin menus
- game/session endpoints are not yet protected by auth guards in this phase

## Phase 1 persistence endpoints

- `POST http://localhost:3000/api/dev/bootstrap-user`
- `GET http://localhost:3000/api/users/:userId/saves`
- `GET http://localhost:3000/api/users/me?userId=:userId`
- `POST http://localhost:3000/api/sessions`
- `GET http://localhost:3000/api/sessions/:sessionId`
- `POST http://localhost:3000/api/sessions/:sessionId/turns`
- `POST http://localhost:3000/api/sessions/:sessionId/finalize`
- `DELETE http://localhost:3000/api/sessions/:sessionId`

## Notes

- Phase 1 uses a local development bootstrap user instead of final JWT auth.
- The backend now also includes a local auth MVP, but the frontend login shell has not been wired yet.
- The next implementation layers are frontend auth integration, route guards, protected game APIs, world upload flows, and server-side LLM orchestration.

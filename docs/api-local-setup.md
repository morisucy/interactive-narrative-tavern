# API Local Setup

## What this adds

This repo now includes a backend skeleton under `apps/api` with:

- NestJS-style module layout
- Prisma service wiring
- health endpoints
- placeholder user and session modules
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

6. Seed ops-console sample data:

```bash
npm run seed:ops-console --prefix apps/api
```

7. Start the API:

```bash
npm run start:dev --prefix apps/api
```

## Health endpoints

- `GET http://localhost:3000/api/health`
- `GET http://localhost:3000/api/ready`

## Notes

- The current API is a foundation, not a finished product.
- Auth, session mutations, LLM orchestration, and admin flows are the next implementation layers.

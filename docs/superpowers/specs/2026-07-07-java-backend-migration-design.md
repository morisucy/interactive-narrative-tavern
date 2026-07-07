# Java Backend Migration Design

## Goal

Migrate the backend of Interactive Narrative Tavern from the current NestJS service to a Java backend while fixing the architectural issues found in the enterprise review. The target is a production-shaped, locally deployable, maintainable Spring Boot modular monolith.

The migration must preserve the working frontend experience and keep existing API behavior stable while the backend is replaced module by module.

## Decision

Use a Java modular monolith first.

- Backend runtime: Java 21
- Framework: Spring Boot 3
- Build tool: Maven
- Persistence: MyBatis Plus
- Auth and permissions: Sa-Token
- Database: keep PostgreSQL for the first migration pass
- Cache: Redis
- Object storage: MinIO
- API documentation: springdoc-openapi
- Deployment: keep the existing Docker Compose and one-command local stack shape

This choice matches the user's current goal: make the project easier to maintain in a Java-heavy enterprise environment without introducing microservice complexity too early.

## Non-Goals

The first Java migration will not split the backend into microservices. Gateway, service registry, distributed tracing infrastructure, and per-service database ownership are intentionally deferred.

The first pass will not redesign the frontend product flow. React, Zustand, and the current page-level interaction model remain in place.

The first pass will not require a database engine switch. PostgreSQL remains the source of truth so the Java backend can be verified against the current data model. A later PostgreSQL-to-MySQL migration can be planned separately if enterprise deployment constraints require it.

## Current Context

The repository currently has:

- React + Vite frontend at the repository root.
- Admin frontend under `apps/admin`.
- NestJS backend under `apps/api`.
- Prisma schema under `prisma/schema.prisma`.
- Docker-backed local infrastructure under `infra/`.
- Local stack scripts under `scripts/`.
- One canonical local config source at `config/local-stack.env`.

The existing NestJS backend already includes useful product work: auth, sessions, quotas, world templates, uploads, audit logs, LLM routing, health checks, and initial ops-console APIs. The Java migration should preserve this product surface while replacing the implementation and tightening enterprise boundaries.

## Why Migrate

NestJS is workable for the prototype, but it is not the best long-term fit for the user's intended maintenance environment. Java/Spring is easier to staff, review, hand over, and operate in many domestic enterprise teams. It also fits the project's expected direction: authentication, permissions, audit trails, quotas, admin operations, deployment records, and future reporting.

The migration is also the right moment to repair architecture debt that would otherwise be carried forward:

- Request DTOs are TypeScript interfaces and do not provide runtime validation.
- Authentication is repeated manually across controllers instead of centralized in guards or annotations.
- Error codes are not yet a stable business contract.
- Ops endpoints and dev helper endpoints need stricter boundaries.
- Quota checking and quota consumption are not atomic enough for multi-user use.
- Logging and health checks exist, but need structured, dependency-aware enterprise behavior.
- Frontend error handling does not yet preserve backend business error codes.

## Migration Strategy

Create a new Java backend under:

```text
apps/server-java
```

Keep the NestJS backend under `apps/api` as a temporary reference implementation during migration. The Java service will expose compatible `/api/...` routes so the frontend can switch with minimal request-shape changes.

The migration will happen by vertical module slices. Each slice ports the current behavior and fixes the known architectural problems for that module before it is considered complete.

## Target Architecture

The Java backend is one deployable application with strict internal module boundaries.

```text
apps/server-java
  pom.xml
  src/main/java/com/intavern
    TavernServerApplication.java
    common/
    config/
    security/
    auth/
    user/
    game/
    world/
    upload/
    quota/
    audit/
    ops/
    llm/
    task/
  src/main/resources
    application.yml
    mapper/
```

### Module Responsibilities

`common`

- API response envelope
- business error codes
- global exception handling
- validation error formatting
- trace id propagation
- pagination types
- request context helpers

`config`

- typed application configuration
- environment validation
- Redis, MinIO, OpenAPI, CORS, and web config
- startup checks for required secrets

`security`

- Sa-Token integration
- login/session interceptors
- permission annotations
- current-user resolver
- public endpoint allowlist

`auth`

- register
- login
- refresh or renew session
- logout
- current user profile
- password hashing and verification
- login failure lockout backed by Redis

`user`

- player profile
- user saves list
- admin user management
- role and capability payloads

`game`

- game session creation
- session ownership checks
- session detail and turn pagination
- turn append
- generated turn finalization
- endgame finalization

`world`

- public and private world template queries
- create, update, archive
- visibility checks
- public list caching

`upload`

- custom world upload
- MinIO object writes
- upload status
- payload size and content-type validation

`quota`

- current quota plan lookup
- atomic usage reservation or consumption
- token and turn accounting
- rollback or release on generation failure

`audit`

- audit log write API for internal modules
- admin query API
- action constants and request id binding

`ops`

- protected ops-console APIs
- pipeline run records
- release records
- deployment records
- future Jenkins or script sync integration

`llm`

- OpenAI-compatible chat completion client
- streaming generation
- circuit breaker
- concurrency control
- request and response logging
- structured response validation

`task`

- scheduled cleanup
- expired session cleanup
- future background jobs

## API Compatibility

The Java backend should keep these route groups stable:

```text
/api/auth/*
/api/users/*
/api/sessions/*
/api/world-templates/*
/api/uploads/*
/api/audit-logs/*
/api/ops-console/*
/api/health
/api/ready
```

The frontend should not need a broad route rewrite. API compatibility is part of the acceptance criteria for each migrated module.

The development bootstrap route should not remain part of the final architecture:

```text
/api/dev/bootstrap-user
```

During migration it may be temporarily implemented behind a development-only profile. It must not be available when `spring.profiles.active=prod`.

## Response Contract

All non-streaming Java APIs return a stable response envelope:

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {},
  "traceId": "request-trace-id",
  "timestamp": 1783420800000
}
```

Pagination returns:

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "items": [],
    "pagination": {
      "page": 1,
      "limit": 20,
      "total": 0,
      "totalPages": 0
    }
  },
  "traceId": "request-trace-id",
  "timestamp": 1783420800000
}
```

Errors return the same outer shape with stable business codes:

```json
{
  "code": "AUTH_INVALID_CREDENTIALS",
  "message": "Invalid email or password.",
  "data": null,
  "traceId": "request-trace-id",
  "timestamp": 1783420800000
}
```

The frontend API client must preserve `code` from the backend instead of collapsing all HTTP failures into a generic client-side error code.

## Error Code Domains

Use clear error-code prefixes:

- `AUTH_*`
- `USER_*`
- `SESSION_*`
- `WORLD_*`
- `UPLOAD_*`
- `QUOTA_*`
- `LLM_*`
- `OPS_*`
- `VALIDATION_*`
- `SYSTEM_*`

The Java backend should keep messages human-readable, but frontend logic should branch on `code`, not message text.

## Auth and Permission Model

Use Sa-Token to centralize auth.

Required capabilities:

- login session creation
- current user lookup
- logout and token invalidation
- role checks
- permission checks
- public endpoint allowlist
- admin-only endpoint protection
- current user injection into controllers

The current repeated `authenticateAccessToken(extractBearerToken(...))` controller pattern should not be copied into Java. Controllers should express auth needs declaratively with annotations and interceptors.

Ops-console APIs and audit-log APIs must require admin access from the start.

## Data Access Design

Use MyBatis Plus mappers and service classes.

Recommended package shape per module:

```text
auth/
  controller/
  service/
  mapper/
  entity/
  dto/
  vo/
```

Entities map to the current database tables. DTOs represent incoming requests. VOs represent API responses. Do not expose persistence entities directly as API responses.

### Naming Policy

The current Prisma schema uses camelCase model fields and will create database naming according to Prisma's migration output. The Java migration must inspect the actual database column names before writing mappers. Mapper XML or MyBatis Plus table annotations should match real table and column names exactly.

## Database Migration Policy

The first Java version reuses the existing schema and data. This keeps migration risk low and gives both backends a common verification target.

Schema changes are allowed only when they fix a verified architecture problem. Examples:

- add indexes required by actual Java query patterns
- add token/session fields required by the Java auth design
- add audit details required by enterprise operations
- add quota reservation fields if atomic quota design requires persistence

Database migrations should move from Prisma-managed assumptions toward SQL migration scripts owned by the Java backend. During the overlap period, schema ownership must be explicit for every new change.

## Module Migration Order

### Phase 0: Java Foundation

Create `apps/server-java` with:

- Spring Boot application skeleton
- Maven build
- health endpoint
- config binding and validation
- global response and exception handling
- trace id filter
- OpenAPI setup
- database, Redis, and MinIO clients
- Dockerfile and local stack integration

Acceptance:

- Java service starts from local config.
- `/api/health` verifies application and database reachability.
- `/api/ready` reports dependency readiness.
- `mvn test` passes.

### Phase 1: Auth and User

Implement:

- register
- login
- refresh or renew session
- logout
- current user
- admin guard
- user saves list shell
- development bootstrap only under dev profile

Fixes included:

- runtime validation for auth DTOs
- Redis-backed login failure lockout
- stable auth error codes
- no public dev helper in production
- no manual token parsing in controllers

Acceptance:

- Existing frontend can authenticate against Java.
- Admin-only APIs reject non-admin users.
- Auth errors preserve backend business codes in the frontend client.

### Phase 2: Game Session Persistence

Implement:

- create session
- list user sessions
- get session detail
- append turn
- finalize session
- delete session
- ownership checks
- turn pagination

Fixes included:

- request DTO validation
- consistent pagination response
- transaction boundaries around character/session/turn writes
- duplicate or invalid state transitions handled with business errors

Acceptance:

- Existing save and resume flows work against Java.
- A user cannot read, modify, or delete another user's sessions.
- Java responses can be mapped to the existing frontend store shape.

### Phase 3: LLM and Quota

Implement:

- chat completion
- streaming completion
- LLM request logging
- circuit breaker
- concurrency guard
- response JSON validation
- quota check and atomic usage flow

Fixes included:

- quota consumption is not a loose check-then-write sequence
- generation failure does not incorrectly consume quota
- malformed LLM output is handled with retry or clear failure codes
- prompt and response logs avoid leaking secrets

Acceptance:

- Generated turns persist correctly.
- Quota limits hold under concurrent requests.
- Streaming errors produce structured events for the frontend.

### Phase 4: World Templates, Uploads, Audit, Ops

Implement:

- public world template list and detail
- private world create, update, archive
- custom world upload
- upload status
- audit log writes and admin queries
- protected ops-console overview, pipelines, releases, deployments

Fixes included:

- world visibility rules are centralized
- public list cache has explicit TTL and invalidation
- upload size and content type are enforced
- audit queries are admin-only
- ops-console APIs are admin-only

Acceptance:

- Public world browsing works unauthenticated where intended.
- Private world and upload records are owner-protected.
- Admin operations are not publicly reachable.

### Phase 5: Cutover and NestJS Removal

Complete:

- switch local proxy and scripts to Java service
- update Docker Compose production service to Java
- retire NestJS runtime from deployment
- keep NestJS source only until parity verification is complete
- remove Prisma runtime after Java migration owns schema changes

Acceptance:

- Frontend and admin app run fully against Java.
- NestJS is no longer required for local stack deployment.
- CI builds Java backend, frontend, and admin frontend.

## Migration and Refactor Rule

Every migrated module must include both behavior parity and architecture repair.

Do not port known NestJS weaknesses into Java for speed. A migrated module is not complete unless it has:

- request validation
- stable business error codes
- declarative auth or explicit public access
- transaction boundaries where writes are grouped
- trace-aware logging
- tests for success and key failure cases

This rule keeps migration and repair aligned instead of creating a second backend with the same architectural debt.

## Frontend Integration

The frontend stays React + Vite.

Required frontend adjustments:

- preserve backend error `code` in `ApiError`
- handle the new response envelope
- remove dependency on `/api/dev/bootstrap-user` for normal flows
- keep existing Zustand state shape during backend migration
- split stores only after Java parity for auth and sessions is stable

Store splitting is valuable, but it is lower priority than backend migration, auth boundaries, and error-code consistency.

## Deployment Design

Keep the local-first stack shape:

```text
config/local-stack.env
  -> scripts/render-stack-config.sh
  -> infra/env/*
  -> apps/server-java application config
  -> scripts/stack-deploy.sh
```

Add Java service config rendering without removing the current NestJS rendering until cutover.

The local stack should be able to run one active API target at a time:

- `API_RUNTIME=nestjs`
- `API_RUNTIME=java`

The final state removes `nestjs` from active deployment, but retaining the switch during migration makes verification safer.

## Testing Strategy

Use layered tests:

- unit tests for services and error handling
- mapper tests for SQL correctness
- integration tests with PostgreSQL and Redis where feasible
- HTTP contract tests for migrated endpoints
- frontend smoke tests against the Java backend

Minimum contract coverage per migrated module:

- success path
- validation failure
- unauthenticated access
- unauthorized access
- missing resource
- ownership mismatch where applicable

## Re-Audit Checklist

Before starting implementation, review the design against these questions:

- Does the Java backend remain a modular monolith rather than drifting into premature microservices?
- Does each migration phase have a clear acceptance boundary?
- Does the plan preserve current frontend routes and payloads where practical?
- Does every known architecture issue have a target repair phase?
- Are dev-only and ops-only endpoints properly isolated?
- Does the deployment plan preserve the one-command local stack?
- Is schema ownership clear during the NestJS-to-Java overlap?
- Can the user stop after Phase 2 and still have a usable local product?

## Risks and Mitigations

Risk: a full rewrite breaks working frontend behavior.

Mitigation: keep NestJS as the reference implementation until Java parity is verified module by module.

Risk: Java migration becomes a broad redesign.

Mitigation: preserve `/api/...` route groups and existing product behavior, then fix architecture inside each migrated module.

Risk: schema ownership becomes confusing while Prisma and Java coexist.

Mitigation: reuse the existing schema initially and record every schema change as an explicit Java migration decision.

Risk: auth behavior changes break current local workflows.

Mitigation: keep a dev-profile bootstrap only during migration, then remove frontend dependency on it before production cutover.

Risk: quota and LLM streaming are harder to port than standard CRUD.

Mitigation: migrate auth and sessions first, then port LLM and quota together with contract tests around generation, streaming errors, and quota accounting.

## Final Acceptance Criteria

The migration is complete when:

- `apps/server-java` is the only deployed backend.
- Frontend and admin app run against Java APIs.
- NestJS is no longer required for local or production stack startup.
- Core routes preserve behavior or have documented frontend-compatible changes.
- Dev helper endpoints are not exposed in production.
- Ops and audit APIs require admin access.
- Business errors use stable codes and frontend preserves them.
- Quota accounting is atomic enough for multi-user use.
- Health checks report database, Redis, MinIO, and LLM readiness separately.
- Local deployment remains one-command from the canonical config file.

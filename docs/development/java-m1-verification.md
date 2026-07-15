# Java M1 Verification

The M1 verification baseline treats PostgreSQL as authoritative. Docker must be running because the normal Java suite starts PostgreSQL 16 containers; an available Docker runtime is never silently skipped.

## Normal verification

From the repository root:

```bash
npm ci
npm ci --prefix tools/openapi
mvn -f apps/server-java/pom.xml test
npm run openapi:check
```

The Maven suite includes fast controller tests, a Flyway schema test against an empty PostgreSQL database, and a real Spring Boot HTTP contract test backed by another empty PostgreSQL database. H2 and in-memory mappers are fast feedback only; they are not M1 integration evidence.

`npm run openapi:check` starts the Java contract test, fetches `/v3/api-docs`, compares it with `packages/api-client/openapi/java-api.json`, regenerates the TypeScript schema into `apps/server-java/target/openapi`, and compares it with the committed shared client.

## Intentional contract updates

After an intentional Java HTTP contract change:

```bash
npm run openapi:update
```

This command performs a clean Java build, starts PostgreSQL, regenerates the committed OpenAPI contract and shared TypeScript schema, and typechecks the client. Review both generated diffs before committing.

## Focused feedback

```bash
mvn -f apps/server-java/pom.xml -Dtest=AuthControllerTest,UserControllerTest test
mvn -f apps/server-java/pom.xml -Dtest=FlywaySchemaTest test
mvn -f apps/server-java/pom.xml -Dtest=OpenApiContractTest test
mvn -f apps/server-java/pom.xml -Dtest=FakeNarrativeModelClientTest test
npm run typecheck:api-client
```

## Failure diagnostics

- Java test reports: `apps/server-java/target/surefire-reports/`
- Generated runtime OpenAPI: `apps/server-java/target/openapi/java-api.json`
- Generated comparison client: `apps/server-java/target/openapi/api-schema.ts`
- A Docker connection failure means Docker Desktop or the CI Docker daemon is unavailable; it is a failed integration precondition, not a skipped test.
- OpenAPI mismatch: inspect the generated contract, then run `npm run openapi:update` only when the contract change is intended.
- Client mismatch: inspect the unified diff printed by `npm run openapi:check`.

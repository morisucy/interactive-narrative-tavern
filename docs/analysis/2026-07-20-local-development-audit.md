# 2026-07-20 Local Development Audit

## Scope

This document records the local configuration, repository cleanup, Docker
runtime status, administrator login information, and focused verification
performed on 2026-07-20. It is an operational handoff, not a replacement for
the product roadmap or the architecture ADRs.

## Confirmed Configuration Facts

The active global Codex configuration is outside this repository at:

`/Users/drago/.codex/config.toml`

The current relevant values are:

```toml
model = "gpt-5.6-sol"
model_reasoning_effort = "xhigh"
```

The file does not contain `fast`, `service_tier`, or `priority`. Therefore
there is no Fast switch in the configuration file to remove. Fast service tier
selection and reasoning effort are separate controls. The setting most likely
to increase response time in this file is `xhigh`; changing it to `medium`
would be a separate speed/quality decision and was intentionally not made in
this audit.

The current file also differs from an earlier user-provided configuration:
the configured provider and endpoint are not the same. The provider endpoint
and credentials are not copied into repository documentation.

The current Codex runtime session's service-tier request cannot be proven from
this repository or from `config.toml` alone. The official manual lookup was
unavailable in this environment, so this document does not claim that the
external provider accepted or rejected a Fast request.

## Repository Cleanup

The following repository hygiene changes were made:

- `.runtime-cutover/` and `.qoder/` were removed from the working tree and
  moved to `/private/tmp/intavern-cleanup.y1wZrL` so that runtime evidence and
  generated documentation remain recoverable during review.
- `.eslintrc.json` was deleted because the project uses the flat
  `eslint.config.js`; the legacy file referenced a rule that is not part of
  the active configuration.
- The empty `exports_list.txt` scratch file was deleted.
- `.runtime-cutover/`, `.qoder/`, `.kiro/`, `config/cutover-*.env`, and
  `exports_list.txt` were added to `.gitignore`.
- `.kiro/` was retained locally because existing migration plans explicitly
  treat it as an unrelated tool directory. It is ignored rather than deleted.
- `config/cutover-e2e.env` and `config/cutover-fail.env` were retained and
  ignored. They contain local database, MinIO, JWT, and bootstrap values and
  must not enter version control.
- The pre-existing modification to `apps/web/package-lock.json` was not
  changed or staged.

Formal repository collaboration documents were staged:

- `AGENTS.md`
- `docs/agents/domain.md`
- `docs/agents/issue-tracker.md`
- `docs/agents/triage-labels.md`

## Local Docker Services

The Compose file is `infra/docker-compose.yml`.

Required infrastructure services:

- `postgres` at `localhost:5432`
- `redis` at `localhost:6379`
- `minio` at `http://localhost:9000` and its console at `http://localhost:9001`

Optional tooling:

- `pgadmin` at `http://localhost:5050`, enabled by the `tools` profile

The current Docker state was read directly:

- `intavern-postgres`: running and healthy
- `intavern-redis`: running and healthy
- `intavern-minio`: running and healthy
- `intavern-pgadmin`: running
- `intavern-minio-init`: exited with code 0

`intavern-minio-init` is the Compose `create-bucket` service. It is an
idempotent one-shot task that sets the MinIO alias, creates the bucket, and
sets the bucket private. An exited state is expected after success. To run it
again:

```bash
docker compose -f infra/docker-compose.yml up create-bucket
```

Start only infrastructure with:

```bash
bash scripts/dev-up.sh
```

Start infrastructure plus pgAdmin with:

```bash
bash scripts/dev-up.sh --profile tools
```

The Java API, player Web app, and admin Web app are launched by the local
stack script rather than this infrastructure Compose file:

```bash
bash scripts/stack-deploy.sh config/local-stack.env
```

The default local application ports are API `3000`, player Web `5173`, and
admin Web `5174`.

## Administrator Accounts

The PostgreSQL database currently contains an `admin@example.com` account in
`ACTIVE` state. The Java local fixture credentials documented by the project
are:

```text
email:    admin@example.com
password: Admin123456!
```

These credentials are for local development and test fixtures only. They are
not production credentials.

There are two other credential paths that must not be confused with the Java
admin fixture:

| Scope | Address | Email | Password | Condition |
| --- | --- | --- | --- | --- |
| Java admin fixture | `http://127.0.0.1:5174` | `admin@example.com` | `Admin123456!` | Local fixture is applied |
| Java first-admin bootstrap | Java API | `admin@example.com` | `admin123456` by local-stack default | Only when bootstrap is explicitly enabled and no admin exists |
| pgAdmin | `http://localhost:5050` | `admin@example.com` | `admin123456` | pgAdmin service is running |

`Admin123456!` and `admin123456` are intentionally different values. The
bootstrap default must not be presented as proof of the password for an
already-created fixture account.

## Verification Results

Focused verification was used to avoid repeatedly running unrelated suites:

- `GenerationTransactionServiceTest`: 4/4 passed.
- `GenerationGovernanceIntegrationTest`: 8/8 passed after the test explicitly
  applies `M1_ACTIVE` before validating compatibility.
- `mvn -DskipTests compile`: passed.
- `git diff --check`: passed.

The first integration run exposed a test-state defect rather than a product
logic defect: policy validation correctly requires ACTIVE world and model
revisions, but the test did not establish that state itself. The test now
uses the existing test-console fixture endpoint and no longer depends on test
method ordering.

The following behavior still lacks complete evidence and remains follow-up
work:

- Fake-LLM plus PostgreSQL end-to-end coverage proving that
  `maxProviderRequests=1` limits both Adventure and custom-world generation to
  one provider request.
- A concurrency test for replacing ACTIVE world/model configuration between
  policy validation and activation.
- Real HTTP permission-matrix coverage for route-only and diagnostics-only
  roles.

## Faster, More Reliable Work Loop

The previous slow loop was caused by several process defects, not by one slow
test:

1. Cross-module implementation started before the API, permission, database,
   and runtime-state acceptance matrix was written down.
2. Integration tests were attempted before Docker/Testcontainers reachability
   was checked.
3. Test fixtures were not always local to the test method, allowing execution
   order to hide missing preconditions.
4. Static review and behavioral review were separated too late.

The working loop used for this audit is now:

1. Read the issue/ADR and define the state and permission matrix.
2. Run static checks for controller permissions, DTO/OpenAPI shape, migrations,
   and runtime consumers.
3. Run pure unit tests and compile checks.
4. Verify Docker reachability before starting Testcontainers integration tests.
5. Run only the focused integration class for the changed vertical slice.
6. Do a final diff/spec review and record unverified boundaries explicitly.

This makes a passing compile or a passing unit test insufficient evidence for a
database-backed workflow, while avoiding a full-suite run for every small
  change.

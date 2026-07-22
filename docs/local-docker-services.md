# Local Docker Services

This project includes a local infrastructure stack for Java development. The canonical full-stack instructions are in the root [README](../README.md).

## Services

- PostgreSQL: `localhost:5432`
- Redis: `localhost:6379`
- MinIO API: `http://localhost:9000`
- MinIO Console: `http://localhost:9001`
- pgAdmin: `http://localhost:5050` using the `tools` profile
- Mailpit SMTP: `localhost:1025` using the `mail` profile
- Mailpit UI: `http://localhost:8025` using the `mail` profile

## Default local credentials

These credentials are for local development only.

### PostgreSQL

- database: `intavern`
- user: `intavern`
- password: `intavern_local_dev`

### MinIO

- user: `minioadmin`
- password: `minioadmin123`
- bucket: `interactive-narrative-tavern`

### pgAdmin

- email: `admin@example.com`
- password: `admin123456`

## Start services

Create the ignored local configuration once. `dev-up.sh` renders the generated `infra/env/*.env` files from this source before invoking Compose; those credential files are intentionally not tracked.

```bash
cp config/local-stack.env.example config/local-stack.env
```

Base stack:

```bash
bash scripts/dev-up.sh
```

Base stack plus pgAdmin:

```bash
bash scripts/dev-up.sh --profile tools
```

To exercise real registration verification and password-reset delivery locally,
set these values in the ignored `config/local-stack.env` before starting the
stack:

```dotenv
ENABLE_MAILPIT=true
INTAVERN_MAIL_ENABLED=true
INTAVERN_EMAIL_VERIFICATION_BYPASS=false
```

`scripts/dev-up.sh` and `npm run stack:deploy` then start the `mail` profile
automatically. Open `http://127.0.0.1:8025` to inspect captured messages; no
mail leaves the local machine. Keep `INTAVERN_MAIL_SMTP_AUTH=false` and
`INTAVERN_MAIL_SMTP_STARTTLS=false` for Mailpit.

To test delivery failure handling, activate `MAIL_TRANSIENT_FAILURE`,
`MAIL_PERMANENT_FAILURE`, or `MAIL_INDETERMINATE` in the Admin Test Console.
Use an `account:<id>` scope for one Account or `global` as a fallback. An exact
Account activation wins over global, is consumed after one matching delivery,
and otherwise expires at its TTL. These scenarios require both a local/test
profile and the Test Console enablement switch and are unavailable in
production. Mailpit remains the separate local mail sink and is not started or
stopped by a Test Console scenario.

## Stop services

```bash
bash scripts/dev-down.sh
```

## View logs

```bash
bash scripts/dev-logs.sh
```

## Suggested connection strings

PostgreSQL:

```text
postgresql://intavern:intavern_local_dev@localhost:5432/intavern
```

Redis:

```text
redis://localhost:6379
```

MinIO S3 endpoint:

```text
http://localhost:9000
```

## Notes

- `pgAdmin` is optional and is behind the `tools` profile.
- `Mailpit` is optional and is behind the `mail` profile. It is disabled by default.
- The MinIO bucket is created automatically by the `create-bucket` init service.
- These services are infrastructure only. Start the Java API, Player Web, and Admin Console with `npm run stack:deploy`, or use the separate development commands documented in the root README.

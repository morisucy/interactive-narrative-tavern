# Local Docker Services

This project now includes a local infrastructure stack for serious development.

## Services

- PostgreSQL: `localhost:5432`
- Redis: `localhost:6379`
- MinIO API: `http://localhost:9000`
- MinIO Console: `http://localhost:9001`
- pgAdmin: `http://localhost:5050` using the `tools` profile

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

Base stack:

```bash
bash scripts/dev-up.sh
```

Base stack plus pgAdmin:

```bash
bash scripts/dev-up.sh --profile tools
```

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
- The MinIO bucket is created automatically by the `create-bucket` init service.
- These services are infrastructure only. The backend application is still the next layer to add.

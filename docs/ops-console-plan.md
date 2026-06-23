# Ops Console Plan

## Important architecture decision

Do not put the deployment console inside pgAdmin itself.

pgAdmin is a database administration tool. It is not the right host for:

- deployment actions
- repository commit history
- pipeline execution status
- build duration and logs
- release version management

The correct approach is:

- keep `pgAdmin` for database inspection only
- add a separate `ops console` in this project
- expose it from the application stack as an admin-only surface

You can place this console:

- as a dedicated admin page in the frontend
- or as a separate small admin frontend under the same repo

## What the ops console should do

The console should support:

- one-click deploy
- manual rollback
- commit history view
- build result and duration view
- release note / version iteration tracking
- deployment audit records
- environment status view

## Recommended architecture

### UI layer

A new admin page or dedicated admin app:

- `ops dashboard`
- `pipeline history`
- `release list`
- `deployment detail`

### API layer

Add an `ops-console` module in the backend.

Responsibilities:

- read release and deployment records
- trigger Jenkins webhook or local deployment job
- store build results and deployment audit
- expose commit / version / rollout metadata

### Data sources

The ops console can aggregate from:

- `git` commit metadata
- `Jenkins` build records
- internal deployment tables
- health checks of local services

## Suggested data model additions

To make this real, add these tables later:

### `deployment_targets`

- `id`
- `name`
- `environment`
- `base_url`
- `deploy_type`
- `is_active`
- `created_at`

### `pipeline_runs`

- `id`
- `pipeline_name`
- `trigger_type`
- `triggered_by`
- `git_branch`
- `git_commit_sha`
- `git_commit_message`
- `status`
- `started_at`
- `finished_at`
- `duration_ms`
- `build_log_url`
- `raw_payload_json`

### `release_versions`

- `id`
- `version_code`
- `git_commit_sha`
- `title`
- `release_note`
- `created_by`
- `created_at`

### `deployment_records`

- `id`
- `release_version_id`
- `pipeline_run_id`
- `deployment_target_id`
- `status`
- `started_at`
- `finished_at`
- `duration_ms`
- `rollback_of_id`
- `detail_json`

## Jenkins integration strategy

Recommended flow:

1. User clicks deploy in ops console.
2. Backend calls Jenkins webhook or Jenkins API.
3. Jenkins runs build and deployment pipeline.
4. Jenkins posts result back to backend or backend polls Jenkins.
5. Backend stores pipeline run and deployment record.
6. Frontend shows status, duration, commit, and release info.

## Local-first rollout

Stage 1:

- placeholder backend endpoints
- local deployment history tables
- manual deploy buttons calling local scripts

Stage 2:

- real Jenkins integration
- commit and build history
- release version notes

Stage 3:

- rollback
- multi-environment deployment targets
- richer release governance

## Current placeholder API

The backend now exposes these placeholders:

- `GET /api/ops-console/overview`
- `GET /api/ops-console/pipelines`
- `GET /api/ops-console/releases`
- `GET /api/ops-console/deployments`

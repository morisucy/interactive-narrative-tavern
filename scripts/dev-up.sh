#!/usr/bin/env bash

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
COMPOSE_FILE="$ROOT_DIR/infra/docker-compose.yml"
CONFIG_FILE="${LOCAL_STACK_CONFIG:-$ROOT_DIR/config/local-stack.env}"

bash "$ROOT_DIR/scripts/render-stack-config.sh" "$CONFIG_FILE"
docker compose -f "$COMPOSE_FILE" up -d --wait "$@"

#!/usr/bin/env bash

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CONFIG_FILE="${1:-$ROOT_DIR/config/local-stack.env}"

if [[ -f "$CONFIG_FILE" ]]; then
  # shellcheck disable=SC1090
  source "$CONFIG_FILE"
fi

RUNTIME_DIR="${STACK_RUNTIME_DIR:-$ROOT_DIR/.runtime}"
COMPOSE_FILE="${STACK_COMPOSE_FILE:-$ROOT_DIR/infra/docker-compose.yml}"

for pid_file in "$RUNTIME_DIR/api.pid" "$RUNTIME_DIR/web.pid" "$RUNTIME_DIR/admin.pid"; do
  if [[ -f "$pid_file" ]]; then
    pid="$(cat "$pid_file")"
    if kill -0 "$pid" >/dev/null 2>&1; then
      kill "$pid" >/dev/null 2>&1 || true
    fi
    rm -f "$pid_file"
  fi
done

docker compose -f "$COMPOSE_FILE" --profile tools --profile mail down

echo "Stack stopped."

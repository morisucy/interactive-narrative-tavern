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

echo "Docker services:"
docker compose -f "$COMPOSE_FILE" ps
echo

for name in api web admin; do
  pid_file="$RUNTIME_DIR/$name.pid"
  if [[ -f "$pid_file" ]] && kill -0 "$(cat "$pid_file")" >/dev/null 2>&1; then
    echo "$name process: running (pid $(cat "$pid_file"))"
  else
    echo "$name process: stopped"
  fi
done

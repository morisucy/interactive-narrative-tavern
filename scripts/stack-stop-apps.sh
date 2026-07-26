#!/usr/bin/env bash

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CONFIG_FILE="${1:-$ROOT_DIR/config/local-stack.env}"

if [[ -f "$CONFIG_FILE" ]]; then
  # shellcheck disable=SC1090
  source "$CONFIG_FILE"
fi

RUNTIME_DIR="${STACK_RUNTIME_DIR:-$ROOT_DIR/.runtime}"

for pid_file in "$RUNTIME_DIR/api.pid" "$RUNTIME_DIR/web.pid" "$RUNTIME_DIR/admin.pid"; do
  if [[ -f "$pid_file" ]]; then
    pid="$(cat "$pid_file")"
    if kill -0 "$pid" >/dev/null 2>&1; then
      kill "$pid" >/dev/null 2>&1 || true
    fi
    rm -f "$pid_file"
  fi
done

kill_port() {
  local port="$1"
  if command -v lsof >/dev/null 2>&1; then
    local pids
    pids="$(lsof -tiTCP:"$port" -sTCP:LISTEN || true)"
    if [[ -n "$pids" ]]; then
      echo "$pids" | xargs kill >/dev/null 2>&1 || true
    fi
  fi
}

kill_port "${API_PORT:-3100}"
kill_port "${WEB_PORT:-5173}"
kill_port "${ADMIN_PORT:-5174}"

echo "Application processes stopped; infrastructure was left running."

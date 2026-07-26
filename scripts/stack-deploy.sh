#!/usr/bin/env bash

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CONFIG_FILE="${1:-$ROOT_DIR/config/local-stack.env}"

if [[ ! -f "$CONFIG_FILE" ]]; then
  echo "Config file not found: $CONFIG_FILE" >&2
  echo "Copy config/local-stack.env.example to config/local-stack.env first." >&2
  exit 1
fi

"$ROOT_DIR/scripts/render-stack-config.sh" "$CONFIG_FILE"

# shellcheck disable=SC1090
source "$CONFIG_FILE"

COMPOSE_FILE="${STACK_COMPOSE_FILE:-$ROOT_DIR/infra/docker-compose.yml}"
RUNTIME_DIR="${STACK_RUNTIME_DIR:-$ROOT_DIR/.runtime}"
LOG_DIR="${STACK_LOG_DIR:-$RUNTIME_DIR/logs}"
API_RUNTIME="${API_RUNTIME:-java}"
HTTP_WAIT_RETRIES="${STACK_HTTP_WAIT_RETRIES:-30}"
HTTP_RETRY_DELAY_SECONDS="${STACK_HTTP_RETRY_DELAY_SECONDS:-2}"
HTTP_CONNECT_TIMEOUT_SECONDS="${STACK_HTTP_CONNECT_TIMEOUT_SECONDS:-2}"
HTTP_MAX_TIME_SECONDS="${STACK_HTTP_MAX_TIME_SECONDS:-5}"

if [[ "$API_RUNTIME" != "java" ]]; then
  echo "The local runtime is Java-only; API_RUNTIME must be java." >&2
  exit 1
fi

if [[ "${RUN_P0_UNIT_GATE:-true}" == "true" ]]; then
  npm run test:p0:unit
fi

mkdir -p "$LOG_DIR"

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

if [[ "${ENABLE_PGADMIN:-true}" == "true" ]]; then
  docker compose -f "$COMPOSE_FILE" --profile tools up -d postgres redis minio pgadmin
else
  docker compose -f "$COMPOSE_FILE" up -d postgres redis minio
fi

if [[ "${ENABLE_MAILPIT:-false}" == "true" ]]; then
  docker compose -f "$COMPOSE_FILE" --profile mail up -d mailpit
else
  docker compose -f "$COMPOSE_FILE" --profile mail stop mailpit
fi

docker compose -f "$COMPOSE_FILE" up -d create-bucket

wait_for_http() {
  local url="$1"
  local retries="${2:-$HTTP_WAIT_RETRIES}"
  local delay="${3:-$HTTP_RETRY_DELAY_SECONDS}"

  for _ in $(seq 1 "$retries"); do
    if curl \
      --connect-timeout "$HTTP_CONNECT_TIMEOUT_SECONDS" \
      --max-time "$HTTP_MAX_TIME_SECONDS" \
      -fsS \
      "$url" >/dev/null 2>&1; then
      return 0
    fi
    sleep "$delay"
  done

  echo "Timed out waiting for $url" >&2
  return 1
}

wait_for_tcp() {
  local host="$1"
  local port="$2"
  local retries="${3:-30}"
  local delay="${4:-2}"

  for _ in $(seq 1 "$retries"); do
    if (echo > "/dev/tcp/$host/$port") >/dev/null 2>&1; then
      return 0
    fi
    sleep "$delay"
  done

  echo "Timed out waiting for tcp://$host:$port" >&2
  return 1
}

wait_for_tcp "$POSTGRES_HOST" "$POSTGRES_PORT"
wait_for_http "http://$MINIO_HOST:$MINIO_PORT/minio/health/live"
if [[ "${ENABLE_MAILPIT:-false}" == "true" ]]; then
  wait_for_http "http://127.0.0.1:8025/"
fi

if [[ ! -d "$ROOT_DIR/node_modules" ]]; then
  npm install --prefix "$ROOT_DIR"
fi

if [[ -d "$ROOT_DIR/apps/admin" ]] && [[ ! -d "$ROOT_DIR/apps/admin/node_modules" ]]; then
  npm install --prefix "$ROOT_DIR/apps/admin"
fi

mvn -f "$ROOT_DIR/apps/server-java/pom.xml" -DskipTests package

API_LOG="$LOG_DIR/api.log"
WEB_LOG="$LOG_DIR/web.log"
ADMIN_LOG="$LOG_DIR/admin.log"
API_PID_FILE="$RUNTIME_DIR/api.pid"
WEB_PID_FILE="$RUNTIME_DIR/web.pid"
ADMIN_PID_FILE="$RUNTIME_DIR/admin.pid"

if [[ -f "$API_PID_FILE" ]] && kill -0 "$(cat "$API_PID_FILE")" >/dev/null 2>&1; then
  kill "$(cat "$API_PID_FILE")" >/dev/null 2>&1 || true
fi

if [[ -f "$WEB_PID_FILE" ]] && kill -0 "$(cat "$WEB_PID_FILE")" >/dev/null 2>&1; then
  kill "$(cat "$WEB_PID_FILE")" >/dev/null 2>&1 || true
fi

if [[ -f "$ADMIN_PID_FILE" ]] && kill -0 "$(cat "$ADMIN_PID_FILE")" >/dev/null 2>&1; then
  kill "$(cat "$ADMIN_PID_FILE")" >/dev/null 2>&1 || true
fi

kill_port "$API_PORT"
kill_port "$WEB_PORT"
kill_port "${ADMIN_PORT:-5174}"

nohup bash -lc "cd \"$ROOT_DIR/apps/server-java\" && set -a && source .env && set +a && exec java -jar target/interactive-narrative-tavern-server.jar" >"$API_LOG" 2>&1 < /dev/null &
echo $! > "$API_PID_FILE"
disown || true

nohup bash -lc "cd \"$ROOT_DIR/apps/web\" && export VITE_API_PROXY_TARGET=\"$API_BASE_URL\" && exec ../../node_modules/.bin/vite --host \"$WEB_HOST\" --port \"$WEB_PORT\"" >"$WEB_LOG" 2>&1 < /dev/null &
echo $! > "$WEB_PID_FILE"
disown || true

if [[ -d "$ROOT_DIR/apps/admin/node_modules" ]]; then
  nohup bash -lc "cd \"$ROOT_DIR/apps/admin\" && export VITE_API_PROXY_TARGET=\"$API_BASE_URL\" && exec ./node_modules/.bin/vite --host \"${ADMIN_HOST:-127.0.0.1}\" --port \"${ADMIN_PORT:-5174}\"" >"$ADMIN_LOG" 2>&1 < /dev/null &
  echo $! > "$ADMIN_PID_FILE"
  disown || true
fi

wait_for_http "$API_BASE_URL/actuator/health/readiness"
wait_for_http "$WEB_BASE_URL"

if [[ -n "${ADMIN_BASE_URL:-}" ]]; then
  wait_for_http "$ADMIN_BASE_URL"
fi

if [[ "${RUN_P0_SMOKE:-true}" == "true" ]]; then
  API_BASE_URL="$API_BASE_URL" \
    P0_EXPECTED_WORLD_CODES="${P0_EXPECTED_WORLD_CODES:-EMBERFALL,NEON_ABYSS,ASHEN_WASTES,ORBITAL_FRONTIER,LAST_HAVEN,VEILED_CITY,BRASS_SKIES,DROWNED_BELL,RED_DUST_FRONTIER,RAIN_NOIR}" \
    P0_ADMIN_EMAIL="${P0_ADMIN_EMAIL:-admin@example.com}" \
    P0_ADMIN_PASSWORD="${P0_ADMIN_PASSWORD:-${INTAVERN_FIXTURE_ADMIN_PASSWORD:-Admin123456!}}" \
    P0_PLAYER_EMAIL="${P0_PLAYER_EMAIL:-user@example.com}" \
    P0_PLAYER_PASSWORD="${P0_PLAYER_PASSWORD:-${INTAVERN_FIXTURE_PLAYER_PASSWORD:-User123456!}}" \
    node "$ROOT_DIR/scripts/p0-smoke.mjs"
fi

echo "Stack deployed."
echo "Config: $CONFIG_FILE"
echo "Frontend: ${WEB_BASE_URL}"
echo "API (${API_RUNTIME}): ${API_BASE_URL}"
echo "Admin: ${ADMIN_BASE_URL:-http://127.0.0.1:5174}"
if [[ "${ENABLE_MAILPIT:-false}" == "true" ]]; then
  echo "Mailpit: http://127.0.0.1:8025"
fi
echo "Logs: $LOG_DIR"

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
API_RUNTIME="${API_RUNTIME:-nestjs}"

mkdir -p "$LOG_DIR"

kill_port() {
  local port="$1"
  if command -v lsof >/dev/null 2>&1; then
    local pids
    pids="$(lsof -ti "tcp:$port" || true)"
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

docker compose -f "$COMPOSE_FILE" up -d create-bucket

wait_for_http() {
  local url="$1"
  local retries="${2:-30}"
  local delay="${3:-2}"

  for _ in $(seq 1 "$retries"); do
    if curl -fsS "$url" >/dev/null 2>&1; then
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

if [[ ! -d "$ROOT_DIR/node_modules" ]]; then
  npm install --prefix "$ROOT_DIR"
fi

if [[ -d "$ROOT_DIR/apps/admin" ]] && [[ ! -d "$ROOT_DIR/apps/admin/node_modules" ]]; then
  npm install --prefix "$ROOT_DIR/apps/admin"
fi

if [[ ! -d "$ROOT_DIR/apps/api/node_modules" ]]; then
  npm install --prefix "$ROOT_DIR/apps/api"
fi

npm run prisma:generate --prefix "$ROOT_DIR/apps/api"
npm run prisma:push --prefix "$ROOT_DIR/apps/api"

if [[ "${ENABLE_SEED_OPS_CONSOLE:-true}" == "true" ]]; then
  npm run seed:ops-console --prefix "$ROOT_DIR/apps/api"
fi

case "$API_RUNTIME" in
  nestjs)
    npm run build:api --prefix "$ROOT_DIR" >/dev/null 2>&1 || npm run build:api --prefix "$ROOT_DIR"
    ;;
  java)
    mvn -f "$ROOT_DIR/apps/server-java/pom.xml" -DskipTests package
    ;;
  *)
    echo "Unsupported API_RUNTIME: $API_RUNTIME. Expected nestjs or java." >&2
    exit 1
    ;;
esac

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

case "$API_RUNTIME" in
  nestjs)
    nohup bash -lc "cd \"$ROOT_DIR/apps/api\" && exec node dist/main.js" >"$API_LOG" 2>&1 < /dev/null &
    ;;
  java)
    nohup bash -lc "cd \"$ROOT_DIR/apps/server-java\" && set -a && source .env && set +a && exec java -jar target/interactive-narrative-tavern-server.jar" >"$API_LOG" 2>&1 < /dev/null &
    ;;
esac
echo $! > "$API_PID_FILE"
disown || true

nohup bash -lc "cd \"$ROOT_DIR\" && exec ./node_modules/.bin/vite --host \"$WEB_HOST\" --port \"$WEB_PORT\"" >"$WEB_LOG" 2>&1 < /dev/null &
echo $! > "$WEB_PID_FILE"
disown || true

if [[ -d "$ROOT_DIR/apps/admin/node_modules" ]]; then
  nohup bash -lc "cd \"$ROOT_DIR/apps/admin\" && exec ./node_modules/.bin/vite --host \"${ADMIN_HOST:-127.0.0.1}\" --port \"${ADMIN_PORT:-5174}\"" >"$ADMIN_LOG" 2>&1 < /dev/null &
  echo $! > "$ADMIN_PID_FILE"
  disown || true
fi

wait_for_http "$API_BASE_URL/api/health"
wait_for_http "$WEB_BASE_URL"

if [[ -n "${ADMIN_BASE_URL:-}" ]]; then
  wait_for_http "$ADMIN_BASE_URL"
fi

echo "Stack deployed."
echo "Config: $CONFIG_FILE"
echo "Frontend: ${WEB_BASE_URL}"
echo "API (${API_RUNTIME}): ${API_BASE_URL}"
echo "Admin: ${ADMIN_BASE_URL:-http://127.0.0.1:5174}"
echo "Logs: $LOG_DIR"

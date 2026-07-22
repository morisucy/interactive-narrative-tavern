#!/usr/bin/env bash

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
COMPOSE_FILE="$ROOT_DIR/infra/docker-compose.yml"
CONFIG_FILE="${LOCAL_STACK_CONFIG:-$ROOT_DIR/config/local-stack.env}"

bash "$ROOT_DIR/scripts/render-stack-config.sh" "$CONFIG_FILE"

# shellcheck disable=SC1090
source "$CONFIG_FILE"

compose_args=(-f "$COMPOSE_FILE")
up_args=()
while (( $# > 0 )); do
  case "$1" in
    --profile)
      if (( $# < 2 )); then
        echo "--profile requires a profile name" >&2
        exit 2
      fi
      compose_args+=(--profile "$2")
      shift 2
      ;;
    --profile=*)
      compose_args+=("$1")
      shift
      ;;
    *)
      up_args+=("$1")
      shift
      ;;
  esac
done

run_compose_up() {
  if (( ${#up_args[@]} > 0 )); then
    docker compose "${compose_args[@]}" up -d --wait "${up_args[@]}"
  else
    docker compose "${compose_args[@]}" up -d --wait
  fi
}

if [[ "${ENABLE_MAILPIT:-false}" == "true" ]]; then
  compose_args+=(--profile mail)
  run_compose_up
else
  docker compose -f "$COMPOSE_FILE" --profile mail stop mailpit
  run_compose_up
fi

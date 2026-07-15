#!/usr/bin/env bash
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repo_root"

mvn -f apps/server-java/pom.xml clean \
  -Dtest=OpenApiContractTest \
  -Dintavern.openapi.update=true \
  test
npm run openapi:generate
npm run typecheck:api-client

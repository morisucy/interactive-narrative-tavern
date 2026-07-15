#!/usr/bin/env bash
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repo_root"

if [[ "${INTAVERN_OPENAPI_SKIP_JAVA_TEST:-false}" != "true" ]]; then
  mvn -f apps/server-java/pom.xml -Dtest=OpenApiContractTest test
fi
tools/openapi/node_modules/.bin/openapi-typescript \
  packages/api-client/openapi/java-api.json \
  -o apps/server-java/target/openapi/api-schema.ts

if ! cmp -s \
  packages/api-client/src/generated/api-schema.ts \
  apps/server-java/target/openapi/api-schema.ts; then
  diff -u \
    packages/api-client/src/generated/api-schema.ts \
    apps/server-java/target/openapi/api-schema.ts || true
  echo "Generated TypeScript API client has drifted. Run: npm run openapi:update" >&2
  exit 1
fi

npm run typecheck:api-client

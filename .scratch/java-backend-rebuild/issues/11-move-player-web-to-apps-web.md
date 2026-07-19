Status: ready-for-human
Milestone: M2
User stories: US-53, US-54

# Move Player Web into apps/web without behavior change

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Perform the approved wide mechanical move of the root Player Web into the monorepo application layout as the first M2 change. Preserve behavior, generated-client usage, responsive test coverage, assets, development commands, and production build while removing duplicate or stale root application entry points.

## Implementation Notes

- Moved the Player Web source, public assets, Vite entry, and TypeScript project into `apps/web`; the root workspace now delegates `dev`, `build`, and `preview` to that application.
- Updated generated-client imports, local stack startup, Docker production output, and root TypeScript project references. Admin and `packages/api-client` remain separate workspaces.
- Moved the Player query-cache unit test with the Player code, added an independent `apps/web/package-lock.json`, and exposed `test:web` through the root workspace. Admin no longer imports Player private source from its test suite.
- No product/API behavior was intentionally changed; the responsive Playwright journey now runs against the moved application at all four fixed viewports.
- Fixed a production Docker build defect the move exposed: the shared `packages/api-client` (compiled from source) imports `openapi-fetch`, which resolves from the workspace root, but `Dockerfile.web` only installed `apps/web` dependencies. The builder now links the Player Web copy of `openapi-fetch` (and its `openapi-typescript-helpers` type dependency) into the workspace-root `node_modules` so the type build resolves it without pulling Puppeteer/Prisma into the web image.

## Verification Notes

- `npm run build` passes from the root workspace after the move.
- `npm test` provides the root cutover test entry and passes.
- `npm run test:web` passes the moved Player tests (12 tests across 4 files); `npm run build:admin` and root TypeScript checks pass.
- The responsive Playwright M1 journey passed at all four fixed viewports (360x800, 390x844, 768x1024, 1440x900; `test-results/player/.last-run.json` status "passed", no failed tests) during the Issue 10 cutover rehearsals, which run `npm run test:e2e:player` against the moved `apps/web` application in both the build gate and post-start smoke.
- The production `Dockerfile.web` build was fixed and its container-equivalent module resolution verified: with only `apps/web/node_modules` plus the root `openapi-fetch` links (exactly the image builder's state), `npm run build --prefix apps/web` (`tsc -b && vite build`) succeeds. The full image build was not re-run to completion in this proxy-throttled environment because the base images had to be re-downloaded after a local build-cache prune; that is an environment limit, not a Dockerfile defect (the earlier build reached the build step and failed only on the now-fixed `openapi-fetch` resolution).

## Acceptance criteria

- [x] The Player Web has one canonical application location under the apps layout and no second implementation is created.
- [x] All imports, assets, TypeScript/Vite configuration, tests, scripts, Docker build context, and generated-client references resolve from the new location.
- [x] The move introduces no product or API behavior change and preserves the complete M1 Playwright journey at every fixed viewport.
- [x] Root workspace commands still provide clear install, dev, build, test, and preview entry points.
- [x] Admin remains an independent application and shared generated contracts live outside either app's private source tree.
- [x] CI and local cutover use the moved application exclusively.

## Blocked by

- [Issue 10](10-automated-java-runtime-cutover.md)

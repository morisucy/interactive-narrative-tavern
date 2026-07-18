Status: needs-triage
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
- No product/API behavior was intentionally changed; responsive Playwright evidence still needs to be rerun against the moved application before this issue can be marked complete.

## Verification Notes

- `npm run build` passes from the root workspace after the move.
- `npm test` provides the root cutover test entry and passes.
- `npm run test:web` passes the moved Player query-cache tests; `npm run build:admin` and root TypeScript checks pass.
- Full responsive Playwright and production Docker build are still follow-up gates for this environment.

## Acceptance criteria

- [ ] The Player Web has one canonical application location under the apps layout and no second implementation is created.
- [ ] All imports, assets, TypeScript/Vite configuration, tests, scripts, Docker build context, and generated-client references resolve from the new location.
- [ ] The move introduces no product or API behavior change and preserves the complete M1 Playwright journey at every fixed viewport.
- [ ] Root workspace commands still provide clear install, dev, build, test, and preview entry points.
- [ ] Admin remains an independent application and shared generated contracts live outside either app's private source tree.
- [ ] CI and local cutover use the moved application exclusively.

## Blocked by

- [Issue 10](10-automated-java-runtime-cutover.md)

Status: ready-for-agent
Milestone: M2
User stories: US-53, US-54

# Move Player Web into apps/web without behavior change

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Perform the approved wide mechanical move of the root Player Web into the monorepo application layout as the first M2 change. Preserve behavior, generated-client usage, responsive test coverage, assets, development commands, and production build while removing duplicate or stale root application entry points.

## Acceptance criteria

- [ ] The Player Web has one canonical application location under the apps layout and no second implementation is created.
- [ ] All imports, assets, TypeScript/Vite configuration, tests, scripts, Docker build context, and generated-client references resolve from the new location.
- [ ] The move introduces no product or API behavior change and preserves the complete M1 Playwright journey at every fixed viewport.
- [ ] Root workspace commands still provide clear install, dev, build, test, and preview entry points.
- [ ] Admin remains an independent application and shared generated contracts live outside either app's private source tree.
- [ ] CI and local cutover use the moved application exclusively.

## Blocked by

- [Issue 10](10-automated-java-runtime-cutover.md)

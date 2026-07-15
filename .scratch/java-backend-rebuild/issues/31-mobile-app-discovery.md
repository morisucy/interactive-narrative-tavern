Status: ready-for-agent
Milestone: Post-M3
User stories: US-54, US-63, US-64

# Research post-M3 mobile App delivery options

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

After commercial readiness, conduct a bounded product and technical discovery for an installable mobile experience. Compare keeping responsive Web only, adding a PWA, wrapping with Capacitor, building React Native, or building native iOS/Android against real product usage and the stable v1 API. Produce a recommendation and follow-up plan, not an App implementation.

## Acceptance criteria

- [ ] The research starts only after M3 sign-off and uses measured mobile Web usage, user needs, performance, support load, and desired device capabilities.
- [ ] Options are compared for Web/code reuse, generated-client reuse, secure token storage, push notifications, deep links, background behavior, media/upload access, weak network, accessibility, testing, App Store policy, release process, and maintenance cost.
- [ ] The study explicitly accounts for online LLM dependence and does not promise offline generation without a separate model architecture.
- [ ] Security analysis covers refresh/session storage, device compromise, local data, certificate/network behavior, secrets, logging, and account deletion.
- [ ] A small prototype is proposed only for unresolved high-risk questions and is not treated as production code.
- [ ] The result recommends one option or responsive Web only, states evidence and trade-offs, estimates new operational obligations, and defines separate implementation issues if approved.
- [ ] No M1-M3 architecture is prematurely changed to accommodate an unselected App stack.

## Blocked by

- [Issue 30](30-commercial-readiness-rehearsal.md)

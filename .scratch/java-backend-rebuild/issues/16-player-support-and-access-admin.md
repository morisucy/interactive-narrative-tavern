Status: ready-for-agent
Milestone: M2
User stories: US-08, US-09, US-10, US-41, US-42, US-43, US-44, US-55

# Deliver Player Support and Access Admin workspaces

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Replace the generic Users/Sessions Admin pages with Player Support and Access and Features workspaces. Support staff can inspect and invoke bounded Account, Authentication Session, Adventure, Role, Feature, and menu commands; access administrators can create Roles from templates and configure Permissions and per-client navigation without frontend-only authorization.

## Acceptance criteria

- [ ] Player Support distinguishes Account, Authentication Session, Adventure, Generation Attempt, and Character in routes and labels.
- [ ] Authorized staff can disable/restore Accounts, revoke sessions, inspect Adventure/Turn/Attempt/quota/version facts, and cancel an active Attempt through domain commands.
- [ ] Admin cannot view/set passwords, issue user tokens, impersonate a Player, edit Adventure state, or execute arbitrary data changes.
- [ ] Access administrators can create/edit Roles, assign fixed Permissions, start from Role Templates, and configure Menu Grants per Client Application.
- [ ] Multiple Roles union effective access; menu visibility never substitutes for Java Permission enforcement.
- [ ] Feature management changes product availability without granting Permission or Quota.
- [ ] Permission catalog, templates, menus, API enforcement, route/action states, and 401/403 tests update in the same slice.
- [ ] Responsive Admin uses drawer navigation and usable table/card transformations at phone, tablet, and desktop sizes.
- [ ] Every sensitive command records actor, reason, target, traceId, and result for Audit consumption.

## Blocked by

- [Issue 02](02-v1-account-auth-and-access.md)
- [Issue 09](09-responsive-adventure-query-state.md)
- [Issue 11](11-move-player-web-to-apps-web.md)

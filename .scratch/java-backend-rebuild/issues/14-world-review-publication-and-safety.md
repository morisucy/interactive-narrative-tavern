Status: ready-for-agent
Milestone: M2
User stories: US-27, US-29, US-30, US-31, US-32, US-45, US-47

# Review, publish, and safety-block World Revisions

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Complete World governance for user and official content. Import official revisions from version-controlled manifests, manage public catalog eligibility through Publication Review, and provide an independent immediate Safety Block that prevents processing or use without rewriting immutable content or existing Turn history.

## Acceptance criteria

- [ ] Official Git manifests import, validate, version, and report drift idempotently without Admin becoming a free-form official content editor.
- [ ] Publication Review has explicit submit, review, approve, reject, withdraw, and audit behavior separate from automated safety checks.
- [ ] Only approved, active, non-blocked Revisions enter the public catalog; private creator access follows its separate policy.
- [ ] Safety Block can immediately prevent new Adventure selection and generation for affected content through a dedicated Permission and Audit record.
- [ ] Blocking a Revision does not silently change an Adventure lifecycle, rewrite a pinned Revision, or mutate committed Turns; affected attempts fail with an explicit capability reason.
- [ ] Review and block actions use bounded task workflows, step-ready audit metadata, and no direct database edits.
- [ ] Content Governance UI is responsive and handles queues, detail comparison, evidence, decisions, and conflict states.
- [ ] Tests cover official import, private/public visibility, concurrent review, block precedence, unblock, pinned Adventure behavior, and authorization.

## Blocked by

- [Issue 06](06-authoritative-adventure-rules.md)
- [Issue 13](13-private-custom-world-revisions.md)

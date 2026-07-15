Status: ready-for-agent

# Java Backend Rebuild PRD

## Problem Statement

Interactive Narrative Tavern 已经拥有可玩的 React 叙事原型、较完整的 NestJS 参考后端、管理端骨架和部分 Spring Boot 基础，但产品权威被拆散在浏览器、NestJS、Java 和重复数据库结构之间。玩家的 Adventure 状态、Prompt、Provider 配置、Event、Ending 和失败恢复仍依赖客户端；Java 还无法完成一条完整玩家链路；管理端混淆产品业务与外部运维；配额、权限、配置版本和测试绕过缺少可审计的唯一来源。

用户需要一条可以持续交付、不会因“全量追平”无限延期的重建路径。Java 必须立即成为唯一新开发目标，在第一条完整玩家链路通过后接管 runtime，再完成能力追平和商业就绪。整个过程必须保留 durable data、避免手工数据库修补、支持本地 Docker 自用，并为未来公开上线和 App 评估留下稳定边界。

## Solution

将 Java Spring Boot modular monolith 建立为 `/api/v1` 唯一产品后端和 Adventure 权威。Player Web 只提交 Player Intent，Java 通过 persistent Generation Attempt 调用模型、校验 Narrative Proposal、运行 versioned Adventure Rules，并以 Adventure snapshot 与 immutable Turn ledger 提交结果。World、Model Profile、Generation Policy 和 Quota 均使用不可变版本与显式发布流程；Role Assignment、固定 Permission catalog、Client Menu 和 Quota Plan/Assignment 分别成为授权、导航和消费政策的唯一来源。

交付分为三个 milestone：M1 在完整玩家 journey 后切换 Java runtime；M2 完成 SSE、自定义 World、New Game Plus、Admin 工作区和全部保留能力并删除 Nest runtime；M3 完成生产安全、隐私、监控、备份恢复、Jenkins 自动化和非功能验收。Player Web 与 Admin Console 在每个 slice 同步响应式适配；M3 后单独研究 App 技术路线。

所有工作以纵向 tracer bullet 发布，每个 slice 同时覆盖持久化、Java、OpenAPI client、Web/Admin、Permission/menu、测试和文档。最高验收 seam 是真实 Java HTTP、Testcontainers PostgreSQL 和 Fake external adapters，而不是只依赖 H2 或 Fake Mapper。

## User Stories

1. **US-01** As a visitor, I want to register an Account, so that I can own persistent Adventures.
2. **US-02** As a new Account owner, I want to verify my email before consuming generation quota, so that account ownership is trustworthy.
3. **US-03** As a local tester, I want an explicitly gated email-verification bypass, so that local development does not depend on real mail delivery.
4. **US-04** As an Account owner, I want to log in with a secure session, so that only I can access my Adventures.
5. **US-05** As an active player, I want my access to refresh without storing a long-lived token in browser storage, so that sessions remain usable and revocable.
6. **US-06** As an Account owner, I want logout and administrator revocation to invalidate Authentication Sessions, so that lost access can be terminated.
7. **US-07** As an Account owner, I want to view and update my profile through the Account API, so that identity language is consistent.
8. **US-08** As a support administrator, I want to disable, restore, and revoke sessions for Accounts, so that I can resolve access and abuse incidents.
9. **US-09** As an Account owner, I want administrators to support me without viewing my password or impersonating me, so that support does not create an account-takeover path.
10. **US-10** As an access administrator, I want custom Roles, built-in Role Templates, fixed Permissions, and per-client menus, so that staff access matches real responsibilities.
11. **US-11** As a player, I want my selected World and Character saved as a Draft Adventure before generation, so that opening failures are recoverable.
12. **US-12** As a player, I want a successful generated Opening committed as the first Turn, so that my Adventure becomes Active only after durable content exists.
13. **US-13** As a player, I want to advance by selecting a server-issued Choice, so that the action is valid for my current Adventure version.
14. **US-14** As a player, I want to submit bounded FreeText intent, so that I can act creatively without sending authoritative state changes.
15. **US-15** As a player with an unreliable network, I want repeated command submission to return the same result, so that retries never create duplicate Turns.
16. **US-16** As a player using multiple tabs, I want stale expected versions rejected clearly, so that concurrent actions cannot overwrite Adventure state.
17. **US-17** As a player, I want a Stop action for in-progress generation, so that I can cancel before a Turn is committed.
18. **US-18** As a player, I want generation to survive refresh or disconnect and be queryable afterward, so that accidental network loss does not waste progress.
19. **US-19** As a player, I want failed, timed-out, or cancelled generation to create no Turn and release quota, so that failures do not corrupt my story or allowance.
20. **US-20** As a player, I want Java to own attributes, Choices, state transitions, and random outcomes, so that the same Adventure cannot diverge across clients.
21. **US-21** As a player, I want eligible Events selected and committed by versioned Rules, so that random events are fair and replayable.
22. **US-22** As a player, I want Ending eligibility and type decided by Rules, so that the model cannot arbitrarily terminate my Adventure.
23. **US-23** As a returning player, I want to list and resume Adventures from the server, so that browser state loss does not lose progress.
24. **US-24** As a player, I want to archive or abandon an Adventure without confusing those actions with deletion, so that lifecycle and retention remain clear.
25. **US-25** As a player, I want to switch to an eligible Model Profile between Turns, so that I can choose generation quality without changing Adventure Rules.
26. **US-26** As a player who completed an Adventure, I want New Game Plus to create a new Adventure linked by Legacy, so that prior achievements inform a new run without reopening history.
27. **US-27** As a player, I want official Worlds loaded from version-controlled manifests, so that canonical content is reviewable and reproducible.
28. **US-28** As a creator, I want to upload or define a custom World, so that I can play in my own setting.
29. **US-29** As a creator, I want to privately use a World Revision after automated checks, so that public review does not block private play.
30. **US-30** As a content reviewer, I want a Publication Review workflow, so that only approved World Revisions enter the public catalog.
31. **US-31** As a safety administrator, I want to apply an immediate Safety Block, so that harmful content cannot be processed even if publication state differs.
32. **US-32** As a player, I want an Adventure to pin one immutable World Revision, so that later edits cannot change an existing playthrough.
33. **US-33** As a safety owner, I want new compatible Generation Policy Releases to protect old Adventures, so that security patches apply without rewriting World Rules.
34. **US-34** As an Account owner, I want to view effective Quota, Usage, Reservations, and reset times, so that I understand available generation capacity.
35. **US-35** As a player, I want quota reserved before provider work and settled only on success, so that concurrent generation cannot overspend or double-charge.
36. **US-36** As a player, I want daily and weekly quota to reset by time window without deleting history, so that allowance recurs predictably and remains auditable.
37. **US-37** As a quota administrator, I want versioned Quota Plans with explicit activation, so that policy changes do not silently alter existing Assignments.
38. **US-38** As a quota administrator, I want time-bounded Assignments and scheduled migration to new revisions, so that Account entitlements are explicit.
39. **US-39** As a quota administrator, I want append-only Adjustments, so that exceptional corrections preserve original Usage facts.
40. **US-40** As an operator, I want concurrent Attempt and quota limits enforced atomically, so that high traffic cannot bypass policy.
41. **US-41** As a support administrator, I want a Player Support workspace, so that Account, Authentication Session, Adventure, and deletion issues are resolved through bounded commands.
42. **US-42** As an access administrator, I want menus and actions grouped by Client Application while Java remains the security authority, so that navigation is customizable without creating frontend-only security.
43. **US-43** As a support administrator, I want to inspect Adventure snapshots, Turns, Attempts, versions, and quota records, so that I can diagnose failures without editing history.
44. **US-44** As a maintainer, I want all local and production data corrections to be reproducible code, migration, fixture, or audited repair jobs, so that manual SQL never becomes hidden state.
45. **US-45** As a content administrator, I want a Content Governance workspace, so that World review, publication, Safety Block, and upload cases are handled directly.
46. **US-46** As a generation administrator, I want Model Profile, Generation Policy, Provider health, and Attempt diagnostics, so that product generation can be governed without exposing credentials.
47. **US-47** As an auditor, I want high-privilege commands, configuration activation, safety events, and repairs recorded, so that sensitive activity is attributable.
48. **US-48** As an operator, I want Admin to show signed Jenkins status and links to specialized consoles, so that I can monitor services without duplicating external operations.
49. **US-49** As a local tester, I want one Test Console for all gated bypasses, fakes, fault injection, fixtures, and diagnostics, so that test behavior is discoverable and safe.
50. **US-50** As a local tester, I want to configure an expiring online model route through Java, so that I can test a temporary provider without exposing cloud credentials to the browser.
51. **US-51** As a tester, I want predefined dependency and generation failures, so that cancellation, fallback, degradation, and recovery are reproducible.
52. **US-52** As a policy administrator, I want Draft, Validated, Active, and Retired configuration revisions, so that save and activation are separate audited decisions.
53. **US-53** As a frontend maintainer, I want Web and Admin to use a generated Java client, so that API drift fails in CI instead of production.
54. **US-54** As a player, I want the full journey usable on phone, tablet, touch, and desktop, so that I can play on my available device.
55. **US-55** As an administrator, I want Admin workflows usable on mobile and desktop, so that urgent observation and support are not tied to one screen size.
56. **US-56** As a local operator, I want a dry-run, resumable, fully automated Java cutover, so that migration does not depend on undocumented manual steps.
57. **US-57** As a data owner, I want durable data preserved and legacy Authentication Sessions revoked at cutover, so that migration is safe without trusting old sessions.
58. **US-58** As an operator, I want structured logs, metrics, dashboards, and alerts, so that failures can be detected and diagnosed.
59. **US-59** As an operator, I want verified PostgreSQL and MinIO backups meeting RPO 15 minutes and RTO 2 hours, so that production data can be recovered.
60. **US-60** As a privileged administrator, I want TOTP MFA and 10-minute step-up for dangerous operations, so that a stolen session cannot immediately perform irreversible actions.
61. **US-61** As an Account owner, I want immediate access revocation, 30-day deletion recovery, and final erase or anonymization, so that deletion is safe and privacy-respecting.
62. **US-62** As a privacy owner, I want raw LLM payloads encrypted and deleted after 30 days, so that sensitive generation data is not retained indefinitely.
63. **US-63** As the product owner, I want commercial readiness proven without being forced to launch publicly, so that operation timing remains a product choice.
64. **US-64** As the product owner, I want a post-M3 App feasibility study, so that PWA, wrapper, cross-platform, and native options are evaluated after the API and product stabilize.

## Implementation Decisions

### Delivery and ownership

- Java is the only new-development backend immediately; NestJS remains a read-only reference until M2 parity and is never a post-cutover rollback target.
- M1 cuts runtime over after the first complete Java-owned player journey. M2 completes accepted capability parity and removes the Nest runtime. M3 proves commercial readiness without requiring public launch.
- Delivery uses vertical slices that update persistence, Java, generated client, UI, access metadata, tests, and docs together.
- PostgreSQL is the authoritative state and only readiness-critical dependency. Redis, MinIO, model providers, mail, Jenkins projection, and the Job Runner degrade named capabilities.
- The current deployment target is single-host Docker Compose operated by Jenkins. Kubernetes, multi-host services, and a separate Worker require later evidence.

### Adventure and generation

- Adventure is the canonical playthrough term. Physical legacy table names may remain temporarily behind MyBatis.
- Adventure lifecycle is Draft, Active, Completed, or Abandoned; archive and deletion are separate dimensions.
- Adventure stores a current snapshot and an immutable completed Turn ledger with optimistic versioning.
- Client commands contain Adventure identity, expected version, command id, and either ChooseOption or FreeText Player Intent.
- Generation Attempt is persistent and separate from Turn. It owns quota reservation, provider calls, validation, cancellation, recovery, and outcome.
- Provider calls execute outside database transactions. Start and completion each use short transactions.
- Browser disconnect does not cancel. Explicit cancellation is best-effort at the provider but authoritative before Turn commit.
- One active Attempt is allowed per Adventure. The same command id is idempotent. A Model Profile permits at most two equivalent provider requests.
- LLM output is an untrusted Narrative Proposal. Adventure Rules decide state, Choices, Events, and Endings.
- Adventures pin World Revisions. Each Attempt pins a Model Profile Revision and a compatible Generation Policy Release.

### Models, Worlds, and configuration

- Players see Model Profiles, never provider credentials or raw routing. They may change an eligible profile between Turns.
- Official World Revisions are Git-authored manifests. User revisions may be privately used after automated checks; public use requires Publication Review.
- Safety Block is independent and immediate.
- Versioned product configuration follows Draft, Validated, Active, Retired. Active revisions are immutable and activation is separately authorized and audited.
- Production Provider routes are deployment-registered. Admin cannot read keys or submit arbitrary endpoints.
- A local/test-only ephemeral online provider is proxied by Java, held only in process memory, expires automatically, and follows normal Attempt, Rules, and Quota flows.

### Account, authorization, and quota

- Product API language uses Account, Player, Character, Adventure, Turn, and Authentication Session.
- Access tokens remain in browser memory; rotating refresh tokens use HttpOnly cookies.
- Production generation requires verified email. Local/test bypass is guarded by Test Console and rejected by production-like profiles.
- Role Assignment is the sole Role source. Multiple Roles union Permissions and Menu Grants; negative Permissions are not supported.
- Java owns a fixed Permission catalog. Roles and per-client menus are customizable and can start from Role Templates.
- Menus never authorize APIs. Java enforces Permission, Account status, ownership, Feature, Quota, MFA, and step-up.
- Admin support uses explicit commands and never impersonates, returns access tokens, reveals passwords, or directly sets passwords.
- Quota Plan Revisions define recurring windows. Assignments pin a revision until explicit migration. Usage is immutable; corrections append Adjustments.

### API, data, and frontend

- All product routes begin at `/api/v1`; v1 becomes compatibility-frozen at M1 cutover. Health and Actuator stay outside the product version namespace.
- Java OpenAPI generates the only shared TypeScript client. No permanent Java/Nest compatibility handling remains.
- Java owns Flyway migrations. Destructive replacement uses expand, backfill, verify, and later contract without automatic down migration.
- Durable business data is preserved at cutover; old Authentication Sessions are revoked and derived state is rebuilt.
- TanStack Query owns server state. Zustand retains only local UI and setup state.
- Player Web and Admin are responsive across fixed phone, tablet, and desktop viewports. Native/PWA delivery is deferred to post-M3 discovery.

### Admin, testing, and operations

- Admin is organized around Overview, Player Support, Access and Features, Quota and Usage, Content Governance, Generation Governance, Audit, Operations, and gated Test Console.
- Admin may inspect Adventure and cancel active Attempts but cannot edit snapshots, Turns, state, narrative, Event, Ending, or database rows.
- Jenkins owns deployment and rollback. Admin observes signed projected status and provides allowlisted external links.
- Test Console requires both local/test profile and explicit startup gate. It exposes only predefined, scoped, expiring Test Scenarios and cannot run arbitrary SQL, scripts, or HTTP targets.
- M1 emits Actuator, Micrometer, structured logs, and capability health. M3 adds Prometheus, Grafana, Alertmanager, and Loki. Tempo is deferred.
- Cutover supports dry-run, resume, explicit restore, and failure-stop semantics. It never automatically starts Nest or restores data.
- Production recovery target is RPO 15 minutes and RTO 2 hours with off-host encrypted backup and rehearsed restore.

## Testing Decisions

- Good tests assert externally observable behavior: committed state, HTTP contract, authorization result, durable rows, emitted status, generated client compatibility, rendered workflow, and recovery outcome. They do not assert private method calls or ORM implementation details.
- The primary integration seam is the real Java HTTP application backed by Testcontainers PostgreSQL and Fake external adapters. H2 and Fake Mapper tests may remain for fast feedback but cannot gate a milestone.
- Adventure Rules receive deterministic pure tests for state transition, Choice validation, Event weighting/cooldown, Ending eligibility, and replayed random facts.
- PostgreSQL integration tests cover Flyway from empty schema, MyBatis quoted identifiers, enums, JSONB, optimistic locks, quota atomicity, Job leases, idempotency, and transaction boundaries.
- Fake LLM E2E covers registration through completed Adventure, including failure, malformed proposal, retry, cancellation, disconnect recovery, quota release, Event, and Ending.
- Contract tests generate the OpenAPI client from a clean build and fail on uncommitted drift. Web and Admin compile only against the generated client.
- Authorization tests cover anonymous 401, missing Permission 403, ownership, disabled Account, Feature, Quota, MFA, and step-up. CI rejects protected operations without Permission metadata and dangling menu/template references.
- Playwright covers the complete Player journey and representative Admin workflows at 360x800, 390x844, 768x1024, and 1440x900, with screenshots and checks for blank content, overlap, overflow, touch targets, virtual keyboard, and responsive navigation.
- Provider contract tests cover OpenAI-compatible, Ollama, LM Studio, temporary online routes, timeout, cancellation, and maximum fallback without using real paid providers in normal CI.
- Cutover tests cover preflight, dry-run, maintenance lock, backup, migration, data validation, failure-stop, resume, smoke, explicit restore, and rejection of Nest rollback.
- M3 tests cover load, concurrent Attempts, dependency degradation, secret/profile fail-closed behavior, alerts, raw payload expiry, account deletion recovery, backup/restore objectives, weak networks, mobile browsers, and production-equivalent rehearsal.
- Existing Nest smoke tests are behavior references. Retained behavior must receive a Java test; rejected behavior must be recorded explicitly before Nest removal.

## Out of Scope

- Payment providers, orders, subscriptions, invoices, refunds, and billing reconciliation.
- Kubernetes, service mesh, service discovery, microservice decomposition, and per-service databases.
- Tempo or another distributed tracing platform during M1-M3.
- Automatic rollback to NestJS or long-term dual-backend compatibility.
- Browser-direct cloud API keys or permanent BYOK credentials.
- Arbitrary database editing, SQL consoles inside Admin, arbitrary scripts, or general infrastructure control from Admin.
- Offline narrative generation. The product requires an LLM; local models are an online local capability.
- Native mobile App or installable PWA implementation before M3 completion.
- Public launch, domain purchase, public registration, and live customer operation as mandatory M3 completion criteria.
- Separate Worker deployment or multi-host scale-out without measured need.

## Further Notes

- Accepted ADR-0015 through ADR-0070 are the decision record for this PRD. If an implementation issue conflicts with an accepted ADR, the ADR wins until explicitly superseded.
- M1 is deliberately smaller than full parity but is not a mock cutover: it must use real PostgreSQL, real Java persistence, the generated client, and a complete responsive player journey.
- M2 parity means accepted target capability, not old endpoint or defect compatibility.
- Permission and menu catalogs evolve with each vertical slice; there is no end-of-project reconstruction phase.
- The App discovery remains a separately tracked post-M3 issue and does not block commercial readiness.

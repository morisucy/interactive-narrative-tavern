# Interactive Narrative Tavern

Interactive Narrative Tavern is a persistent interactive-story domain in which a player advances an adventure through choices and generated narrative.

## Play

**Adventure（冒险）**:
A player's persistent, recoverable playthrough in one world with one character.
_Avoid_: Game Session, gameplay session, save

**Draft Adventure（草稿冒险）**:
An Adventure whose world and character are saved but whose opening Turn has not completed successfully.
_Avoid_: Failed Adventure, unsaved setup

**Active Adventure（进行中冒险）**:
An Adventure with a successful opening Turn that can accept further player intent.
_Avoid_: Live session, active save

**Completed Adventure（已完成冒险）**:
An Adventure that reached a canonical ending and no longer accepts player intent.
_Avoid_: Finished session, endgame save

**Abandoned Adventure（已放弃冒险）**:
An Adventure explicitly ended by the player without reaching a canonical ending; it cannot be resumed.
_Avoid_: Paused Adventure, deleted save

**Archive（归档）**:
A reversible visibility choice that hides an Adventure from the normal list without changing its lifecycle.
_Avoid_: Adventure status, deletion

**Turn（回合）**:
One player intent and the resulting narrative state transition within an Adventure.
_Avoid_: Round, message

**Player Intent（玩家意图）**:
The player's requested next action, expressed only as choosing a current Choice or submitting bounded free text.
_Avoid_: State update, Turn payload, user action type

**Choice（选项）**:
A server-issued action available for one specific Adventure version and selected by its opaque identifier.
_Avoid_: Client impact, option text as identity

**Narrative Proposal（叙事提案）**:
Untrusted generated narrative and proposed outcomes that must be validated before they can become a Turn.
_Avoid_: Turn result, authoritative state

**Adventure Rules（冒险规则）**:
The deterministic, versioned constraints that decide whether a Narrative Proposal can become an Adventure state transition.
_Avoid_: Prompt, model instructions, client validation

**Event（事件）**:
A rules-selected occurrence whose eligibility, outcome, and state effects are committed as part of a Turn.
_Avoid_: LLM random event, client random effect

**Ending（结局）**:
The rules-determined terminal outcome that turns an Active Adventure into a Completed Adventure.
_Avoid_: LLM-selected ending, endgame screen

**Generation Attempt（生成尝试）**:
One idempotent effort to turn player intent into a validated narrative transition; it may fail or be cancelled and does not itself change an Adventure.
_Avoid_: Turn, LLM call, request

**Generation Cancellation（生成取消）**:
An explicit player request that prevents an active Generation Attempt from committing a Turn; stopping provider computation is best-effort, but an incidental client disconnect is never a cancellation.
_Avoid_: Browser disconnect, undo Turn, delete Attempt

**Generation Policy Release（生成策略版本）**:
An immutable platform-level safety, output-contract, and model-adaptation policy selected for a Generation Attempt independently of the Adventure's pinned World Revision.
_Avoid_: World prompt, Adventure Rules, mutable global prompt

**Model Profile（模型档位）**:
A player-visible generation quality and capability tier whose underlying model providers and routing policy are controlled by the system.
_Avoid_: Provider, model name, API configuration

**Model Profile Revision（模型档位版本）**:
An immutable configuration snapshot of a Model Profile selected for one Generation Attempt, including its capability and routing policy at that time.
_Avoid_: Adventure model, provider selection, mutable profile

**Save（存档）**:
A recoverable persisted state or list projection of an Adventure, not an independently owned domain entity.
_Avoid_: Save entity, Adventure record

## Worlds

**World（世界）**:
A stable catalog identity for a setting, independent of any one editable or playable version.
_Avoid_: World Template, world configuration

**World Revision（世界版本）**:
An immutable playable version of a World containing the narrative basis and Adventure Rules pinned by an Adventure.
_Avoid_: World snapshot, mutable template, character world config

**Publication Review（发布审核）**:
The decision process that determines whether a World Revision may be shared through the public catalog; it does not govern its creator's private use.
_Avoid_: Safety review, private-use approval

**Safety Block（安全封禁）**:
A protective restriction applied to content that must not be processed or used, independent of publication approval.
_Avoid_: Publication rejection, moderation status

## Access and consumption

**Role（角色）**:
A named bundle of Permissions that can be assigned alongside other Roles to an Account; effective Role-based access is the union of all assigned Roles.
_Avoid_: User type, account type, single user role

**Permission（权限）**:
A stable, server-enforced authorization to perform a specific protected operation.
_Avoid_: Feature, menu access, role check

**Role Template（角色模板）**:
A system-defined reusable starting bundle of Permissions and per-client Menu Grants from which an editable Role can be created.
_Avoid_: Hard-coded Role, automatically synchronized Role

**Client Application（客户端应用）**:
A first-party user interface, such as Player Web or Admin Console, with its own navigation catalog and menu projection.
_Avoid_: Browser, device, Authentication Session

**Menu Grant（菜单授权）**:
A Role's visibility assignment for navigation items in one Client Application; it never authorizes the protected operation behind that navigation.
_Avoid_: Permission, API authorization, Feature

**Feature（功能）**:
A product capability that may be enabled or disabled independently of authorization; enabling it never grants Permission.
_Avoid_: Permission, entitlement

**Quota Plan（配额方案）**:
A reusable policy defining consumption limits and model-related capabilities.
_Avoid_: User quota, subscription

**Quota Plan Revision（配额方案版本）**:
An immutable version of a Quota Plan defining one or more metered limits and their recurring evaluation windows.
_Avoid_: Daily reset record, mutable plan limits, Account balance

**Quota Window（配额窗口）**:
One bounded evaluation period for a metered limit; entering a new window excludes older Usage without clearing or rewriting it.
_Avoid_: Usage reset, deleted history, Quota Plan version

**Quota Assignment（配额分配）**:
The time-bounded association that makes one Quota Plan effective for a user.
_Avoid_: User quota, quota copy

**Usage（用量）**:
The metered consumption that has been successfully incurred by a user.
_Avoid_: Quota, allowance

**Quota Reservation（配额预占）**:
A temporary hold on allowance while a Generation Attempt is in progress; it becomes Usage on success or is released on failure.
_Avoid_: Usage, deduction

**Quota Adjustment（配额调整）**:
An append-only administrative correction to an Account's allowance calculation that preserves the original Usage and records its amount, reason, effective period, and actor.
_Avoid_: Edited Usage, overwritten balance, arbitrary quota value

## Identity

**Account（账号）**:
An authenticated identity that owns access policy, quota, usage, and Adventures.
_Avoid_: User, login user, member

**Pending Account（待验证账号）**:
A registered Account that has not completed email verification and cannot create Adventures or consume LLM quota.
_Avoid_: Guest, inactive player

**Active Account（有效账号）**:
An email-verified, enabled Account that may use capabilities granted by its access and quota policy.
_Avoid_: Logged-in user, active session

**Deletion-Pending Account（待删除账号）**:
An Account whose owner requested deletion and whose access is revoked during a recoverable retention period before erasure or anonymization.
_Avoid_: Disabled Account, banned Account

**Player（玩家）**:
An Account while participating in the Adventure experience; it is not a separate authenticated identity.
_Avoid_: User, Character

**Character（角色）**:
The fictional persona through which a Player experiences one Adventure.
_Avoid_: User role, Account, player profile

**Legacy（传承）**:
The predecessor relationship through which a new Adventure derives versioned New Game Plus benefits from a Completed Adventure.
_Avoid_: Reused Character, reopened Adventure, client cycle state

**Authentication Session（认证会话）**:
A revocable period of authenticated access for one Account; it is unrelated to an Adventure.
_Avoid_: Session, game session

**Account Recovery Token（账号恢复令牌）**:
A short-lived, single-use proof sent to an Account's verified address for exactly one verification or password-reset purpose; using it never grants unrelated Account status changes.
_Avoid_: Authentication token, reusable recovery code, support override

**Mail Delivery（邮件投递）**:
A durable decision to deliver one Account verification or recovery message, identified independently from provider attempts and outcomes without exposing its secret payload.
_Avoid_: Email log, token, verified Account, Authentication Session

## Operations

**Test Console（测试控制台）**:
The single local/test-only administrative surface for explicitly enabled non-production bypasses, ephemeral integrations, deterministic fakes, and fault injection.
_Avoid_: Production settings, general Admin Console configuration, permanent secret store

**Test Scenario（测试场景）**:
A predefined, scoped, expiring combination of fixtures, fake behavior, controlled time, or injected failure selectable through Test Console.
_Avoid_: Arbitrary script, manual SQL, production override

**Configuration Revision Lifecycle（配置版本生命周期）**:
The shared `DRAFT -> VALIDATED -> ACTIVE -> RETIRED` publication lifecycle for versioned product policy, in which only an explicit activation changes future behavior. `RETIRED` is the normal terminal state; a separately authorized, password-step-up-protected, audited reactivation may explicitly return an immutable revision to `ACTIVE` when a governance workflow defines that command.
_Avoid_: Save-and-apply, in-place active edit, deployment lifecycle

**Admin Console（管理端）**:
The internal, task-oriented surface for product administration and read-only service monitoring; service operations remain in their specialized consoles.
_Avoid_: Database editor, infrastructure control plane, generic CRUD panel

**Ops Console（运维入口）**:
The administrative observation and navigation surface that shows a read-only projection of Jenkins state and links authorized operators back to Jenkins.
_Avoid_: Pipeline runner, deployment authority, Jenkins replacement

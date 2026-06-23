# Interactive Narrative Tavern 商业化实施路线图

## 1. 文档目标

这份文档将目标商业架构翻译成一个可以在当前单仓项目中逐步执行的实施路线图。

路线图的目标是：

- 优先建立商业级鉴权与访问控制
- 保持当前前端迭代节奏
- 当前阶段继续把所有服务放在一个项目里
- 但同时为未来拆分保留明确边界

## 2. 交付原则

1. 先建立业务边界，再增加基础设施复杂度。
2. 不允许浏览器暴露 provider 密钥或敏感配置。
3. 先完成 auth 与权限控制，再扩展更多产品面。
4. 每个阶段都必须可以独立交付和验证。
5. 优先以后端强制策略为准，前端只做能力感知与体验控制。

## 2.1 当前进度快照（2026-06-23）

### 当前状态

- 整体状态：进行中
- 当前主分支工作方向：`feature-backend-service-20260623`
- 当前策略：保留现有前端可独立开发，同时在同仓内补齐本地可部署后端与数据库基础层

### 已完成

- 本地 Docker 基础设施已接通：
  - PostgreSQL
  - Redis
  - MinIO
  - pgAdmin
- `apps/api` 后端骨架已建立：
  - Prisma 模块
  - health 模块
  - users 模块
  - game-sessions 模块
  - ops-console 模块
- Phase 1 第一段持久化已完成：
  - 开发态用户自举
  - 创建会话
  - 追加回合
  - 会话详情读取
  - 存档列表读取
  - 会话完结与删除
- 前端已接入第一阶段持久化能力：
  - 本地开发用户绑定
  - 冒险过程持久化
  - 本地存档恢复
- 商业化数据库基础层已完成首版：
  - `AuthSession`
  - `Permission`
  - `RoleDefinition`
  - `RolePermission`
  - `UserRoleAssignment`
  - `FeatureFlag`
  - `UserFeatureAssignment`
  - `QuotaPlan`
  - `QuotaPlanAssignment`
  - `AdminMenu`
  - `AssetObject`
  - `SaveExportJob`
- 商业化种子数据已完成首版：
  - 超管 / 测试 / 普通用户默认账号
  - 角色目录
  - 权限目录
  - 角色权限映射
  - 功能开关目录
  - 用户功能开关映射
  - 配额方案
  - 用户配额绑定
  - 后台菜单
  - ops console 示例数据
- 文档与 README 已更新：
  - 本地推表流程
  - 本地初始化种子流程
  - 默认测试账号信息
- 商业鉴权后端 MVP 已完成：
  - `POST /api/auth/login`
  - `POST /api/auth/refresh`
  - `POST /api/auth/logout`
  - `GET /api/auth/me`
  - 基于 `AuthSession` 的会话存储与 token 轮换
  - 基于数据库计算的 capability payload
- 前端登录壳层已完成首版：
  - 登录页
  - 本地 token 持久化
  - 启动时登录态恢复
  - 登录后存档列表自动刷新
  - 普通用户默认禁用自定义世界入口
- 游戏会话接口已开始接入登录保护：
  - 创建会话
  - 读取会话
  - 保存列表
  - 追加回合
  - 完结会话
  - 删除会话

### 已验证

- `npm run build:api`
- `node apps/api/test/session-persistence.smoke.mjs`
- `node apps/api/test/commercial-foundation.smoke.mjs`
- `node apps/api/test/auth-capability.smoke.mjs`

### 进行中

- 从“开发态 bootstrap identity”过渡到全面按登录态驱动业务
- 更完整的前端权限路由守卫

### 下一步建议顺序

1. 落地 `auth` 模块：
   - 已完成后端接口
2. 前端接入登录页与 auth store
   - 已完成首版
3. 用正式登录态替换剩余开发自举调用
4. 按 capability 继续细化前端功能开放边界
5. 启动后台管理台第一批页面

## 3. 实施阶段

## Phase 0：基础对齐

### 当前状态

- 状态：大部分完成

### 当前说明

- 单仓多应用方向已明确
- API、前端、Prisma、Docker 目录边界已建立
- 共享 capability 契约尚未最终落地，留待 auth 阶段完成

### 目标

在新增商业能力前，先把仓库结构方向、共享契约和基础规范对齐。

### 交付内容

- 明确目标应用边界：`web`、`api`、未来 `admin`、未来 `worker`
- 建立共享 DTO / 类型策略
- 统一错误返回结构
- 统一 request id 与日志约定

### 涉及文件与模块

- `apps/api/src/config`
- `src/types`
- 未来 `packages/shared-types`
- 文档与 README

### 验收标准

- API 与前端对 capability payload 有稳定一致的契约
- 文档已经明确说明单仓多应用的目标方向

## Phase 1：商业鉴权基线

### 当前状态

- 状态：前后端首版均已完成，正在进入“全面替换开发态身份模型”阶段

### 已完成部分

- 初始化账号已具备
- `AuthSession` 表已落库
- 用户 profile / quota / role / feature 基础数据已可供鉴权模块使用
- 登录接口
- refresh token 接口
- logout 接口
- `me` 能力接口
- token 会话轮换
- capability payload 首版
- 前端登录页
- 前端 token 恢复
- 前端 capability 初始化

### 未完成部分

- 首个管理员安全初始化流程
- 业务接口鉴权守卫
- 用正式登录态完全替换当前开发态 `bootstrap-user`
- 更细粒度的前端登录后体验控制

### 目标

用真实登录流程替换当前开发态 bootstrap identity。

### 范围

- 登录页
- access token + refresh token 流程
- 首个管理员自举
- 认证后的 `me` 接口

### 后端模块

- `auth`
- `users`
- `sessions-auth`

### 前端模块

- `LoginView`
- auth store
- 基于 auth 的应用启动流程

### 数据新增

- `AuthSession` 已完成
- `RefreshToken` 当前通过 `AuthSession` 结构承载，后续如需单独拆表可再扩展

### 初始化账号要求

本阶段应同时补齐种子账号：

- `admin@example.com`
- `tester@example.com`
- `user@example.com`

并在 seed 中完成：

- 默认密码哈希写入
- 角色绑定
- 默认 profile 写入
- 初始 quota 绑定

### API 接口

- `POST /api/auth/login`
- `POST /api/auth/logout`
- `POST /api/auth/refresh`
- `GET /api/auth/me`
- `POST /api/admin/bootstrap-first-admin`

### 验收标准

- 用户可从前端完成登录
- 页面刷新后前端能恢复登录状态
- 后端可以撤销 refresh session
- 首个管理员账号可以安全初始化

## Phase 2：角色、权限、功能与配额框架

### 当前状态

- 状态：数据库基础与能力计算首版已完成，权限执行层未完成

### 已完成部分

- 角色表
- 权限表
- 角色权限映射
- 功能开关表
- 用户功能开关映射
- 配额方案与配额绑定表
- 默认种子数据
- capability payload 角色 / 权限 / 功能 / 配额 / 菜单聚合

### 未完成部分

- 后端权限守卫
- 前端 capability store
- 路由与菜单守卫

### 目标

建立商业化访问控制模型。

### 范围

- 角色定义
- 权限分配
- 功能开关分配
- 配额判断骨架

### 后端模块

- `roles`
- `permissions`
- `feature-flags`
- `quotas`

### 数据新增

- `RoleDefinition` 已完成
- `Permission` 已完成
- `RolePermission` 已完成
- `FeatureFlag` 已完成
- `UserFeatureAssignment` 已完成
- `QuotaPlan` 已完成
- `QuotaPlanAssignment` 已完成
- `UserPermissionOverride` 暂未引入，当前先采用“角色 + 用户功能开关 + 配额”组合

### 后台表初始化要求

本阶段应同步初始化：

- 角色表数据
- 权限目录数据
- 功能开关目录数据
- 默认角色权限映射
- 默认测试账号功能映射
- 默认普通用户基础能力映射

### 前端范围

- 从 `/auth/me` 获取 capability store
- 路由守卫
- 菜单守卫
- feature gating wrapper

### 验收标准

- admin / tester / user 三类账号返回不同能力集
- 前端根据 capability 响应，而不是只写死 role 判断
- 即使绕过前端，后端也能阻止越权访问

## Phase 3：玩家端壳层强化

### 当前状态

- 状态：已启动第一段，尚未切入正式登录态

### 已完成部分

- 冒险会话与回合持久化
- 用户级存档列表读取
- 本地恢复存档

### 未完成部分

- 真实登录用户接管存档归属
- 个人中心
- 配额展示
- 按 capability 控制玩法入口

### 目标

让游戏前台真正以“已登录商业用户应用”的方式运行。

### 范围

- 存档归属到真实账号
- 用户级历史记录
- 个人中心
- 配额展示
- 按能力控制玩法入口

### 后端模块

- `game-sessions`
- `game-turns`
- `users`
- `quotas`

### 前端模块

- 当前游戏应用
- 与登录用户绑定的存档列表
- 基于 capability 的功能显示控制

### 验收标准

- 普通用户只能看到自己的存档
- tester / admin 可以看到额外开放功能
- 普通用户只能看到授权允许的玩法能力

## Phase 4：后台管理台基线

### 当前状态

- 状态：未开始页面开发，数据库菜单基础已完成

### 已完成部分

- 后台菜单表
- 默认菜单种子数据
- ops console 相关数据表与示例数据

### 未完成部分

- `apps/admin` 独立入口
- 后台登录
- 用户、角色、权限、功能、配额、世界管理页面

### 目标

建立第一个正式内部管理产品面。

### 范围

- 独立后台前端入口
- 用户管理页
- 角色与权限页
- 配额页
- 世界模板页
- 后台菜单与导航能力

### 后端模块

- `admin-console`
- `users`
- `roles`
- `permissions`
- `quotas`
- `worlds`

### 前端模块

- `apps/admin` 或过渡期 admin route 区域
- admin layout
- 受保护导航

### 验收标准

- admin 可管理用户角色、权限、功能开关、配额
- tester 只能访问被允许的内部页面
- 普通用户无法进入后台路由

### 推荐后台页面落地顺序

1. 登录页
2. 首页仪表盘
3. 用户列表页
4. 用户详情页
5. 角色权限页
6. 功能开关页
7. 配额页
8. 世界模板页

## Phase 5：世界与资源管理

### 当前状态

- 状态：未开始，资源元数据表已预留

### 目标

让自定义世界和文件流程具备产品级能力。

### 范围

- 自定义世界上传元数据
- MinIO 对象存储接入
- 审核状态
- 解析任务分发

### 后端模块

- `assets`
- `custom-worlds`
- `moderation`
- `worker`

### 数据新增

- `AssetObject`
- 扩展现有 `CustomWorldUpload`

### 服务协作关系

本阶段各服务建议按如下方式配合：

- `web/admin` 负责上传交互与状态展示
- `api` 负责写入对象元数据与任务记录
- `minio` 保存实际文件
- `worker` 负责异步解析与审核任务
- `postgres` 保存审核状态与解析结果

### 验收标准

- 上传数据稳定持久化
- 管理后台可以审核自定义世界
- 可以按账号能力关闭某些用户的自定义世界上传功能

## Phase 6：服务端 LLM 网关

### 目标

把所有模型调用迁移到后端。

### 范围

- provider adapter
- prompt version 管理
- 请求日志
- usage 计量
- 服务端超时与 fallback 逻辑

### 后端模块

- `llm-gateway`
- `prompt-templates`
- `usage-metering`

### 数据新增

- 扩展 `LlmRequestLog`
- 可选新增 prompt version 实体

### 验收标准

- 浏览器不再需要 provider secrets
- 每次模型调用都能追溯到用户与会话
- 可以按用户与账号类型统计 token 使用量

### 服务协作关系

本阶段模型调用链路应固定为：

- `web` -> `api`
- `api` -> `llm-gateway`
- `llm-gateway` -> `ollama / cloud provider`
- `api` -> `postgres` 记录请求
- `api` -> `redis` 做短时缓存或限流状态

## Phase 7：运维与发布管理

### 目标

把当前 ops 方向真正落成内部控制台。

### 范围

- 发布版本记录
- 部署记录
- 流水线历史
- 提交元数据展示

### 后端模块

- `ops-console`
- `release-management`

### 现有数据表

- `DeploymentTarget`
- `PipelineRun`
- `ReleaseVersion`
- `DeploymentRecord`

### 验收标准

- admin 可查看部署与发布历史
- 后续 Jenkins 或 CI 集成有稳定 API 承接点

### 服务协作关系

推荐设计为：

- `admin` 中的 ops 页面调用 `api`
- `api` 调 `ops-console` 模块
- `ops-console` 读写 `PipelineRun / ReleaseVersion / DeploymentRecord`
- 后续由 Jenkins Webhook 或手动触发写入这些记录

## 4. 跨阶段实现决策

### 4.1 API 风格

优先使用 REST。

原因：

- 更容易按路由做权限控制
- 更容易通过 Swagger 文档化
- 更适合 auth、admin、gameplay 这几类流程

### 4.2 共享契约策略

建议使用共享 TypeScript DTO 契约或生成式 client types。

最低要求：

- 前端不得手写一套和后端脱节的 auth capability 结构

### 4.3 错误结构

所有业务错误建议统一为：

```json
{
  "code": "permission_denied",
  "message": "You do not have access to this feature.",
  "requestId": "..."
}
```

### 4.4 权限执行规则

每个受保护后端接口都必须校验：

- 是否已认证
- 账号状态是否可用
- 是否拥有所需 permission 或 feature

前端检查只用于体验提示，不能替代后端安全控制。

## 5. 推荐代码落地顺序

### 后端优先新增顺序

1. `auth`
2. `roles`
3. `permissions`
4. `feature-flags`
5. `quotas`
6. `admin-console`

### 前端优先新增顺序

1. 登录页
2. auth store
3. `me` 初始化
4. 受保护壳层
5. admin 入口

## 6. 目录演进路线

### 短期

- 玩家前端继续保留在当前根目录应用
- 后端继续保留在 `apps/api`
- admin 可先采用两种方案之一：
  - 临时放在 `src/admin/*`
  - 如果准备好了，直接建立 `apps/admin`

### 中期推荐

- 将当前根目录前端迁移到 `apps/web`
- 新建 `apps/admin`
- 新建 `apps/worker`
- 引入 `packages/shared-types`

## 6.1 服务设计与部署顺序建议

如果按单仓商业化路线推进，建议服务建设顺序如下：

1. `postgres`
  - 先稳定 schema 和 migration
2. `api`
  - 先做 auth 和 capability
3. `web`
  - 接登录与能力控制
4. `admin`
  - 接用户、权限、配额管理
5. `redis`
  - 接 refresh token、限流、队列状态
6. `minio`
  - 接资源上传
7. `worker`
  - 接解析、审核、导出
8. `ops-console`
  - 接发布与部署数据

## 7. 商业级 seed 数据策略

本地开发至少需要预置这些账号：

- 首个 admin 账号
- tester 账号
- normal user 账号

还应预置这些基础数据：

- 默认角色
- 默认权限
- 功能目录
- 默认配额方案
- 默认后台菜单
- 预设世界模板

这一层对本地可重复验证非常关键。

## 8. 各类账号验证计划

### Admin 验证

- 能登录
- 能进入玩家端
- 能进入后台
- 能进入 ops 区域
- 能管理用户与功能配置

### Tester 验证

- 能登录
- 能访问全部游戏功能
- 只能访问被允许的调试/后台页面
- 没有危险系统级操作权限，除非额外授权

### User 验证

- 能登录
- 能进入玩家端
- 只看到允许的功能
- 看不到后台导航

## 9. 推荐的下一次 Sprint

下一轮最应该做的是：

1. `auth/login/me/logout/refresh`
2. 首个 admin 自举
3. role 与 permission 表
4. feature flag 与 quota 计算逻辑
5. 登录页与前端 auth shell
6. admin / tester / user seed 账号

同时建议补这几项：

7. 后台菜单定义表或后台菜单常量
8. 超管/测试/用户默认权限映射
9. 默认 quota plan 数据

这是当前最有价值的商业化基础，因为后面的所有能力都依赖账号与策略控制。

## 10. “走上商业化正轨”的定义

当以下条件满足时，项目就真正进入商业化轨道：

- 用户通过真实 auth 流程登录
- 不同账号类型对应后端强制执行的策略
- 前端展示与后端策略保持一致
- 存档与 gameplay 绑定真实账号
- 后台控制不再混进玩家页面
- 运维元数据能在独立内部界面中查看

## 11. 最终实施建议

当前最正确的实施方式是：

以单仓模块化单体形式推进商业系统。

现在先把所有服务都放在一个项目里，但每个新增子系统都按“未来可独立拆服务”的标准去设计。

这样可以同时获得：

- 当前阶段最高的架构质量
- 未来最小的拆分风险
- 从原型走向产品最清晰的升级路径

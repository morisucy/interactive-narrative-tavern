# Interactive Narrative Tavern 商业化单仓目标架构

## 1. 文档目标

这份文档用于定义当前项目从原型升级为商业化产品时的目标架构方案。当前阶段仍然保持：

- 所有服务都放在一个仓库中
- 所有核心系统仍然在一个项目内交付

目标是：

- 具备商业级账号与权限边界
- 具备稳定的游戏持久化能力
- 具备可控的功能开放与灰度能力
- 具备后台管理与运维可见性
- 具备未来可拆分的清晰模块边界

这份文档优先考虑长期架构质量，而不是短期迁移成本。

## 2. 产品定位

这个系统不只是一个游戏前端，而是一个多界面的产品系统，至少包含四个产品面：

1. 面向玩家的游戏前台
2. 身份、账号、权益控制后端
3. 后台管理控制台
4. 运维与发布控制台

因此架构必须同时支持：

- 面向消费者的游戏流程
- 面向内部人员的管理流程
- 基于角色的权限边界
- 基于账号类型的功能开放策略
- 发布、部署、审计相关元数据

## 3. 仓库策略

当前阶段建议继续保持单仓库。

但单仓不等于“所有职责混在一个应用里”，正确形态应该是：

- 一个仓库
- 多个应用
- 若干共享包
- 一套基础设施目录
- 一套统一的环境配置策略

### 3.1 目标仓库结构

```text
interactive-narrative-tavern/
├── apps/
│   ├── web/                    # 玩家前台
│   ├── admin/                  # 后台管理与运维前端
│   ├── api/                    # 核心业务后端 API
│   └── worker/                 # 异步任务、解析、通知
├── packages/
│   ├── shared-types/           # 前后端共享 DTO 与枚举
│   ├── auth-core/              # 鉴权、权限、功能判断核心
│   ├── game-core/              # 游戏领域契约与共享逻辑
│   ├── ui-kit/                 # 共享 UI 能力（如需要）
│   └── config-core/            # 共享配置读取与校验
├── prisma/
│   ├── schema.prisma
│   └── migrations/
├── infra/
│   ├── docker-compose.yml
│   ├── env/
│   └── docker/
├── config/
│   ├── local-stack.env
│   └── *.example
├── scripts/
├── docs/
└── .runtime/
```

### 3.2 当前过渡策略

仓库不需要一次性物理重排到位。

短期可以继续保留：

- 当前根目录 Vite 应用作为临时 `web`
- 当前 `apps/api` 作为后端入口

但从现在开始新增的所有能力，都应该按上面的目标结构来设计。

## 4. 系统架构

### 4.1 当前阶段应包含的运行服务

商业化单仓版本建议运行这些服务：

- `web`
- `admin`
- `api`
- `worker`
- `postgres`
- `redis`
- `minio`
- `pgadmin`
- 可选本地模型路由器，例如 `ollama`

### 4.2 各服务职责

`web`

- 玩家登录
- 世界选择
- 角色创建
- 游戏进行
- 存档列表
- 用户资料

`admin`

- 用户管理
- 角色与权限管理
- 功能开关管理
- 配额管理
- 世界模板管理
- 会话与审核查看
- ops console 页面

`api`

- 鉴权
- 账号与权益判断
- 游戏持久化
- 资源元数据
- 后台管理 API
- 运维 API

`worker`

- 自定义世界解析
- 审核扫描
- 导出生成
- 通知投递
- 长耗时模型或批处理任务

`postgres`

- 结构化业务数据唯一真实数据源

`redis`

- 刷新会话存储
- 请求限流
- 队列状态
- 短时缓存

`minio`

- 上传资源
- 世界源文件
- 导出压缩包
- 生成产物

`pgadmin`

- 仅用于数据库查看与调试

### 4.3 其他服务设计说明

为了把系统做成商业化单仓版本，除了 `web / admin / api` 之外，其余几个服务也需要从一开始就有清晰定位。

`postgres`

- 作为主业务数据库
- 保存用户、权限、世界、会话、回合、审核、发布、部署等结构化数据
- 采用 Prisma schema 统一管理
- 后续必须从 `db push` 过渡到正式 migration 流程

`redis`

- 当前阶段用于：
  - refresh token 会话缓存
  - 登录态撤销列表
  - 请求限流
  - worker 队列状态
  - 临时任务结果缓存
- 不作为核心业务唯一数据源

`minio`

- 当前阶段作为对象存储
- 保存：
  - 用户上传图片
  - 自定义世界原始文件
  - 导出存档压缩包
  - 生成型资源产物
- 元数据必须落 PostgreSQL，不直接只靠对象存储路径管理

`worker`

- 当前阶段可以与 `api` 共用一套代码库
- 但部署入口、任务处理逻辑、重试策略要独立
- 适合承载：
  - 自定义世界解析
  - 审核扫描
  - 导出任务
  - 模型批处理

`ollama / 模型网关`

- 当前阶段可保留本地模型入口
- 长期不应由浏览器直接访问
- 必须通过 `api -> llm-gateway -> provider` 路径统一接入

`jenkins / ci`

- 当前阶段可以先不强依赖
- 但 `ops-console` 的数据结构应提前按后续可接 Jenkins / GitHub Actions 设计
- 包括：
  - pipeline run
  - release version
  - deployment record
  - rollback record

## 5. 架构风格

推荐的后端架构风格是：

- 模块化单体
- Clean Architecture 分层边界
- 领域导向模块组织
- 外部系统通过显式 adapter 接入

具体来说：

- 当前先保持一个后端部署单元
- 代码按业务模块拆分，而不是只按技术类型堆在一起
- 将框架实现细节与核心用例逻辑隔离
- 为未来抽离 worker 或 ops 子系统保留边界

### 5.1 后端模块内部层次

每个后端模块建议遵循以下结构：

```text
module/
├── controllers/       # REST 入口
├── dto/               # 请求与响应载体
├── guards/            # 路由级权限控制
├── services/          # 用例编排层
├── domain/            # 模块核心规则与策略
├── repositories/      # Prisma 持久化访问层
├── mappers/           # 数据转换
└── events/            # 内部事件（如需要）
```

### 5.2 依赖方向

- controllers 依赖 services
- services 依赖 repositories 与 domain policies
- repositories 依赖 Prisma
- 外部集成通过 adapters 进入系统
- domain policies 尽量避免直接依赖框架细节

## 6. 领域模块地图

系统建议围绕以下模块构建。

### 6.1 身份与访问控制模块

- `auth`
- `users`
- `roles`
- `permissions`
- `feature-flags`
- `quotas`
- `sessions-auth`
- `audit-log`

### 6.2 游戏业务模块

- `worlds`
- `characters`
- `game-sessions`
- `game-turns`
- `save-exports`
- `llm-gateway`
- `prompt-templates`
- `usage-metering`

### 6.3 内容与审核模块

- `assets`
- `custom-worlds`
- `moderation`

### 6.4 运维与管理模块

- `admin-console`
- `ops-console`
- `release-management`
- `deployment-records`

## 7. 商业化权限模型

权限系统不能只依赖角色判断。

正确的商业化模型是三层组合：

1. role
2. permission
3. feature 与 quota

### 7.1 角色

推荐角色：

- `GUEST`
- `USER`
- `PREMIUM`
- `TESTER`
- `MODERATOR`
- `ADMIN`
- 后续可选：`OPS_ADMIN`

角色的作用：

- 决定用户的大身份类型
- 提供默认权限策略基线
- 但不独立决定所有具体功能边界

### 7.2 权限

权限用于控制后台动作和受保护系统面的访问能力。

推荐第一批权限码：

- `access_admin_console`
- `access_ops_console`
- `manage_users`
- `manage_roles`
- `manage_permissions`
- `manage_feature_flags`
- `manage_quotas`
- `manage_world_templates`
- `review_custom_world_uploads`
- `view_all_sessions`
- `view_usage_reports`
- `manage_deployments`
- `view_audit_logs`

### 7.3 功能开关

功能开关用于控制玩家前台能力以及部分内部功能开放范围。

推荐第一批功能码：

- `play_game`
- `use_custom_world`
- `use_premium_model`
- `use_experimental_model`
- `export_save`
- `import_save`
- `view_session_debug`
- `access_story_replay`
- `access_beta_worlds`

### 7.4 配额

配额控制的是“能用多少”，而不是“能不能用”。

推荐第一批配额：

- 每日回合数限制
- 每日 token 限制
- 最大角色数量
- 最大活动会话数量
- 最大上传次数
- 最大自定义世界文件大小

### 7.6 后台菜单与能力映射建议

后台权限不应只停留在接口级，还应映射到后台菜单与页面。

推荐第一批后台菜单：

- 仪表盘
- 用户管理
- 角色管理
- 权限管理
- 功能开关管理
- 配额管理
- 世界模板管理
- 自定义世界审核
- 会话查看
- 使用量报表
- 发布记录
- 部署记录
- 审计日志

建议菜单与权限一一对应，避免页面显示与接口权限不一致。

### 7.5 生效权限计算方式

后端建议按以下顺序计算有效能力：

1. 校验账号状态是否可用
2. 加载角色默认能力
3. 加载分配权限
4. 加载功能开关
5. 加载有效配额记录
6. 应用用户级 override

前端不应该自己发明权限规则，而应该消费后端计算好的 `me` 能力载荷。

## 8. 本项目中的账号类型设计

### 8.1 超管账号

超管账号可以：

- 进入玩家前台
- 进入后台管理
- 进入 ops console
- 管理用户、权限、配额、世界、版本与发布

### 8.2 测试账号

测试账号可以：

- 进入玩家前台
- 使用全部游戏功能
- 访问部分调试或审核页面
- 默认不应拥有危险系统级管理权限，除非明确额外授予

### 8.3 普通用户账号

普通用户可以：

- 进入玩家前台
- 仅使用被功能开关和配额允许的产品能力
- 默认不显示后台入口

## 9. 前端架构

前端建议演进为三层 shell。

### 9.1 公共壳层

- 登录
- 注册
- 找回密码
- 邀请或引导页

### 9.2 玩家壳层

- 世界选择
- 角色创建
- 游戏进行
- 存档
- 个人中心
- 权益展示

### 9.3 后台壳层

- dashboard
- users
- roles
- permissions
- quotas
- worlds
- sessions
- ops console

### 9.4 前端权限控制策略

前端应该实现：

- 路由守卫
- 菜单守卫
- 组件级能力守卫
- 对部分被禁能力展示禁用态而非完全隐藏

前端从后端接收统一能力载荷，例如：

```json
{
  "user": { "id": "u1", "role": "TESTER" },
  "permissions": ["access_admin_console", "view_all_sessions"],
  "features": ["play_game", "use_custom_world", "use_premium_model"],
  "quota": {
    "dailyTurnLimit": 999999,
    "maxCharacterCount": 999
  }
}
```

## 10. 鉴权设计

### 10.1 推荐鉴权机制

- 本地部署基线使用邮箱/密码登录
- JWT access token
- refresh token 轮换
- refresh token 持久化到 PostgreSQL 或 Redis-backed session store
- 浏览器客户端可使用 httpOnly cookie

### 10.2 必备鉴权能力

- 登录
- 登出
- 刷新 token
- 撤销会话
- 禁用账号
- 强制踢出所有登录设备
- 首个管理员自举

### 10.3 鉴权接口

推荐第一批接口：

- `POST /api/auth/login`
- `POST /api/auth/logout`
- `POST /api/auth/refresh`
- `GET /api/auth/me`
- `POST /api/admin/bootstrap-first-admin`

## 11. 数据模型扩展

当前 schema 已经包含：

- `User`
- `PlayerProfile`
- `UserQuota`
- `Character`
- `GameSession`
- `GameTurn`
- `WorldTemplate`
- `CustomWorldUpload`
- 运维相关表

为了支持目标商业架构，建议再补以下模型：

### 11.1 鉴权与登录会话模型

- `AuthSession`
- `RefreshToken`
- 可选 `LoginAttempt`

### 11.2 权限模型

- `RoleDefinition`
- `Permission`
- `RolePermission`
- `UserPermissionOverride`
- `FeatureFlag`
- `UserFeatureAssignment`

### 11.3 配额与套餐版本模型

- 保留 `UserQuota`
- 可选新增 `QuotaPlan`
- 可选新增 `QuotaPlanAssignment`

### 11.4 资源与导出模型

- `AssetObject`
- `SaveExportJob`

## 11.5 后台与鉴权相关表结构建议

为了支撑商业级后台管理、权限控制和初始化账号，建议在现有 Prisma 结构上补以下数据表。

### AuthSession

用途：

- 保存登录会话
- 支持多端登录
- 支持主动登出、失效控制、风控

建议字段：

- `id`
- `userId`
- `sessionTokenHash`
- `refreshTokenHash`
- `deviceInfo`
- `ipAddress`
- `userAgent`
- `status`
- `expiresAt`
- `lastActiveAt`
- `createdAt`
- `updatedAt`

### Permission

用途：

- 定义系统内所有权限码

建议字段：

- `id`
- `code`
- `name`
- `module`
- `description`
- `createdAt`
- `updatedAt`

### RoleDefinition

用途：

- 定义系统角色，不与枚举强耦合

建议字段：

- `id`
- `code`
- `name`
- `description`
- `isSystem`
- `createdAt`
- `updatedAt`

### RolePermission

用途：

- 建立角色与权限的多对多关系

建议字段：

- `id`
- `roleId`
- `permissionId`
- `createdAt`

### UserRoleAssignment

用途：

- 支持一个用户拥有多个角色，或者保留未来扩展空间

建议字段：

- `id`
- `userId`
- `roleId`
- `assignedBy`
- `assignedAt`

### FeatureFlag

用途：

- 定义可控制的产品能力

建议字段：

- `id`
- `code`
- `name`
- `description`
- `category`
- `defaultEnabled`
- `createdAt`
- `updatedAt`

### UserFeatureAssignment

用途：

- 为用户授予、关闭或覆盖某项功能

建议字段：

- `id`
- `userId`
- `featureId`
- `enabled`
- `assignedBy`
- `assignedAt`

### QuotaPlan

用途：

- 定义标准配额方案

建议字段：

- `id`
- `code`
- `name`
- `dailyTurnLimit`
- `dailyTokenLimit`
- `maxCharacterCount`
- `maxActiveSessionCount`
- `canUploadCustomWorld`
- `canUsePremiumModels`
- `createdAt`
- `updatedAt`

### QuotaPlanAssignment

用途：

- 让用户绑定一个套餐方案，保留版本化空间

建议字段：

- `id`
- `userId`
- `quotaPlanId`
- `effectiveFrom`
- `effectiveTo`
- `assignedBy`
- `createdAt`

### AssetObject

用途：

- 保存 MinIO 中文件对象的元数据

建议字段：

- `id`
- `ownerUserId`
- `bucket`
- `objectKey`
- `originalFileName`
- `mimeType`
- `sizeBytes`
- `visibility`
- `checksum`
- `createdAt`

### SaveExportJob

用途：

- 记录导出存档任务

建议字段：

- `id`
- `userId`
- `sessionId`
- `status`
- `exportFileId`
- `failureReason`
- `createdAt`
- `updatedAt`

## 11.6 现有表与目标后台的关系

当前已有表与未来后台功能的关系如下：

- `User`
  - 用户管理主表
- `PlayerProfile`
  - 玩家档案页、个人设置
- `UserQuota`
  - 用户配额详情页
- `WorldTemplate`
  - 世界模板管理页
- `Character`
  - 玩家角色查看
- `GameSession`
  - 会话列表、状态管理
- `GameTurn`
  - 回合日志、调试查看
- `CustomWorldUpload`
  - 自定义世界上传与审核
- `ModerationCase`
  - 审核工作台
- `AuditLog`
  - 审计页
- `PipelineRun / ReleaseVersion / DeploymentRecord`
  - ops console

## 11.7 初始化账号与后台基础数据方案

系统初始化时，必须预置一批可直接使用的账号与后台基础数据。

### 初始化账号

建议至少预置：

1. 超管账号

- 邮箱：`admin@example.com`
- 用户名：`admin`
- 角色：`ADMIN`
- 默认拥有全部权限

2. 测试账号

- 邮箱：`tester@example.com`
- 用户名：`tester`
- 角色：`TESTER`
- 默认拥有全部游戏功能与部分后台查看权限

3. 普通用户账号

- 邮箱：`user@example.com`
- 用户名：`user`
- 角色：`USER`
- 仅具备基础前台能力

### 初始化密码策略

本地开发环境可以预置默认密码，例如：

- `Admin123456!`
- `Tester123456!`
- `User123456!`

但必须要求：

- 首次登录可提示修改
- 正式环境不允许默认弱密码继续使用

### 初始化后台基础数据

系统初始化还应一并写入：

- 角色定义
- 权限目录
- 功能开关目录
- 标准配额方案
- 默认角色权限映射
- 默认菜单定义
- 预设世界模板

## 11.8 后台菜单表结构建议

如果你后面希望后台菜单也可配置，建议补：

### AdminMenu

建议字段：

- `id`
- `code`
- `name`
- `path`
- `icon`
- `parentId`
- `sortNo`
- `requiredPermissionCode`
- `isVisible`
- `createdAt`
- `updatedAt`

用途：

- 控制后台导航结构
- 让菜单、权限和路由配置统一

## 12. 后台管理台设计

后台管理台应该是正式产品面，而不是一个调试页。

### 12.1 第一批后台页面

- 登录页
- dashboard
- users
- roles
- permissions
- feature flags
- quotas
- worlds
- sessions
- moderation
- audit logs

### 12.2 用户管理页能力

针对每个用户，后台应支持：

- 启用或禁用账号
- 分配角色
- 授予或撤销权限
- 授予或撤销功能开关
- 修改配额
- 查看会话历史

## 13. Ops Console 设计

`pgAdmin` 必须继续只负责数据库管理。

项目应有独立 ops console，用于：

- 版本记录
- 构建记录
- 部署记录
- 回滚事件
- 提交元数据
- 流水线状态

目前已有的 ops 表已经适合这个方向：

- `DeploymentTarget`
- `PipelineRun`
- `ReleaseVersion`
- `DeploymentRecord`

## 13.1 后台服务与运维服务的边界

`admin-console` 与 `ops-console` 不应混在一个“万能后台页”中。

推荐边界：

`admin-console`

- 面向产品、运营、审核、客服、内容管理
- 管用户、权限、世界、配额、会话

`ops-console`

- 面向技术负责人、运维、发布管理
- 管版本、部署、构建、回滚、环境

这样后面角色授权更清晰，也方便把部分页面只开放给超管或运维角色。

## 14. LLM 架构

长期来看，浏览器不应该继续直接调用模型提供方。

商业化目标应该是：

- 前端调用后端
- 后端构建 prompt 上下文
- 后端选择 provider 与 model
- 后端记录请求与响应
- 后端进行 usage 计量

### 14.1 LLM 后端职责

- provider 抽象
- prompt 版本管理
- 响应结构校验
- 超时处理
- 重试与 fallback 逻辑
- token 统计
- 审计与回放支持

## 15. Worker 架构

Worker 当前不一定要独立部署，但代码必须按未来可拆的标准组织。

第一批 worker 任务：

- 自定义世界解析任务
- 审核扫描任务
- 存档导出任务
- 发布元数据同步任务

Redis 可以作为队列传输层或任务状态层。

## 16. 配置架构

配置必须继续保持集中化。

保留一个统一配置源作为本地部署输入：

- `config/local-stack.env`

其它服务 env 文件可以继续存在，但它们应当是“渲染产物”，而不是人工主编辑源。

## 17. 安全边界

商业化单仓架构必须保证：

- 所有密钥仅在后端保存
- 浏览器不暴露模型或供应商密钥
- 所有受保护操作由后端做鉴权
- 所有高权限操作进入审计日志
- 请求限流
- 账号状态校验
- 权限校验在后端强制执行，而不是只在前端控制

## 18. 可观测性

最低可观测性要求：

- 结构化日志
- request id 关联
- 稳定错误码
- 管理操作审计日志
- 模型调用 usage 日志
- 所有运行服务的健康检查

## 19. 测试策略

### 19.1 后端

- 鉴权与权限策略单元测试
- auth、用户访问、会话持久化集成测试
- 受保护路由 API 测试

### 19.2 前端

- auth shell 渲染测试
- route guard 测试
- capability 渲染测试
- 存档/恢复集成测试

### 19.3 端到端

- admin 登录
- tester 登录
- user 登录
- 验证不同账号看到的导航和功能差异
- 创建会话并恢复会话

## 20. 当前阶段的非目标

当前阶段不强制要求：

- 微服务拆分
- 多仓库拆分
- Kubernetes 编排
- 公网 SaaS 计费集成

这些能力可以在流量和组织规模真正需要时再考虑。

## 21. 最终架构结论

当前产品方向下，最佳架构方案是：

- 一个仓库
- 多个应用
- 模块化单体后端
- 以 NestJS + Prisma + PostgreSQL 作为核心平台
- React 分别承载玩家端与后台端
- 权限采用角色、权限、功能开关、配额四层组合
- worker 级能力预留，但不过早拆微服务

这是当前项目从原型走向商业化时最强的基础方案，既能保留当前开发效率，也能为未来的服务拆分保留足够清晰的边界。

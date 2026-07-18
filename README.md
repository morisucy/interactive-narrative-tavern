# Interactive Narrative Tavern

一个正在从“纯前端叙事原型”升级为“本地可部署全栈项目”的交互式文字 RPG。

当前仓库已经具备：

- React + Vite Player Web（`apps/web`）
- 本地 Docker 基础设施
- Prisma 数据模型
- NestJS 风格 API 骨架
- PostgreSQL / Redis / MinIO 本地开发环境
- 运维控制台 API 占位模块

## 当前架构

本地开发环境分为这几层：

- `apps/web`: Player Web 唯一实现和构建入口
- `apps/api`: 本地后端骨架
- `prisma/schema.prisma`: 数据库模型定义
- `infra/docker-compose.yml`: 本地基础设施编排
- `scripts/`: 启停和日志脚本

本地服务关系：

- 前端 `web` -> 后端 `api`
- 后端 `api` -> PostgreSQL
- 后端 `api` -> Redis
- 后端 `api` -> MinIO
- 后端 `api` -> 后续本地或云端 LLM

## 环境要求

需要本机具备：

- Node.js 20+
- npm
- Docker Desktop 或等效 Docker 环境

## 单配置一键部署

如果你要的是“只维护一个配置文件，然后一键把所有服务都拉起来”，现在已经有这套入口了。

这套入口更适合：

- 第一次初始化本地全栈环境
- 想验证整套服务能否同时启动
- 需要一次性拉起 Docker 基础设施、API、前端

它不等于日常改一行代码就要重复跑一次。日常开发依然建议用下面的开发模式。

## 日常开发模式

### 1. 只改前端页面

如果你只是调页面、动画、交互、组件样式：

```bash
npm run dev
```

这时你不需要启动后端，也不需要数据库。

### 2. 做前后端联调

如果你改的是会话存档、数据库读写、后端接口：

```bash
npm run infra:up
npm run dev:api
npm run dev
```

这也是当前最推荐的本地开发方式：

- `infra:up` 启动 PostgreSQL / Redis / MinIO / pgAdmin
- `dev:api` 启动 NestJS API
- `dev` 启动 Vite 前端热更新

### 3. 当前 Phase 1 持久化说明

现在已经接通了第一阶段的后端持久化链路：

- 登录态用户
- 创建会话
- 持久化回合
- 保存列表读取
- 恢复存档

当前这版已经切入本地登录壳层：

- 前端启动后会先进入登录页
- 使用 `seed:commercial` 写入的默认账号登录
- 登录后自动加载 capability、配额和存档
- 当前游戏接口已经开始要求 Bearer token

### 1. 复制总配置文件

```bash
cp config/local-stack.env.example config/local-stack.env
```

以后你只需要改这一份：

- 数据库账号密码
- Redis / MinIO / pgAdmin 端口
- API / Web 端口
- JWT 密钥
- 默认管理员账号
- Ollama 地址
- 运行日志目录
- 项目路径和 compose 路径

### 2. 一键部署整套本地环境

```bash
npm run stack:deploy
```

这个命令会自动完成：

- 渲染各服务所需的 env 文件
- 启动 Docker 基础设施
- 安装依赖（若缺失）
- 生成 Prisma Client
- 同步数据库结构
- 写入商业化基础种子数据
- 启动 API
- 启动前端

### 3. 查看运行状态

```bash
npm run stack:status
```

### 4. 停止整套环境

```bash
npm run stack:stop
```

## 分步部署流程

### 1. 启动基础设施

```bash
bash scripts/dev-up.sh
```

如果你想顺手带上 pgAdmin：

```bash
bash scripts/dev-up.sh --profile tools
```

### 2. 初始化 API 环境变量

```bash
cp apps/api/.env.example apps/api/.env
```

### 3. 安装 API 依赖

```bash
npm install --prefix apps/api
```

### 4. 生成 Prisma Client

```bash
npm run prisma:generate --prefix apps/api
```

### 5. 将 schema 同步到本地 PostgreSQL

```bash
npm run prisma:push --prefix apps/api
```

### 6. 写入数据库初始化数据

```bash
npm run seed:commercial
```

这一步会写入：

- 超管 / 测试 / 普通用户默认账号
- 角色定义、权限目录、角色权限映射
- 功能开关目录、用户功能开关映射
- 配额方案、用户配额绑定
- 后台菜单
- ops console 示例数据

默认测试账号：

- `admin@example.com` / `Admin123456!`
- `tester@example.com` / `Tester123456!`
- `user@example.com` / `User123456!`

### 7. 启动本地 API

```bash
npm run dev:api
```

### 8. 启动前端

```bash
npm run dev:web
```

## 常用命令

一键部署整套环境：

```bash
npm run stack:deploy
```

查看整套环境状态：

```bash
npm run stack:status
```

停止整套环境：

```bash
npm run stack:stop
```

启动基础设施：

```bash
npm run infra:up
```

停止基础设施：

```bash
npm run infra:down
```

查看基础设施日志：

```bash
npm run infra:logs
```

启动前端：

```bash
npm run dev:web
```

启动 API：

```bash
npm run dev:api
```

生成 Prisma Client：

```bash
npm run prisma:generate
```

同步数据库结构：

```bash
npm run prisma:push
```

写入商业化数据库种子：

```bash
npm run seed:commercial
```

构建 API：

```bash
npm run build:api
```

写入运维控制台示例数据：

```bash
npm run seed:ops-console --prefix apps/api
```

## 本地服务地址

前端：

- `http://localhost:5173`

API：

- `http://localhost:3000`

健康检查：

- `http://localhost:3000/api/health`
- `http://localhost:3000/api/ready`

PostgreSQL：

- host: `localhost`
- port: `5432`
- database: `intavern`
- user: `intavern`
- password: `intavern_local_dev`

Redis：

- `redis://localhost:6379`

MinIO：

- API: `http://localhost:9000`
- Console: `http://localhost:9001`
- user: `minioadmin`
- password: `minioadmin123`

pgAdmin：

- `http://localhost:5050`
- email: `admin@example.com`
- password: `admin123456`

## 当前后端状态

当前 API 已经从纯骨架进入第一阶段可联调状态，已经具备：

- NestJS 启动结构
- Prisma 连接 PostgreSQL
- 健康检查接口
- 本地开发用户自举接口
- Session / Turn 持久化接口
- 保存列表和恢复读取接口
- ops-console 示例接口

已验证可用的接口：

- `GET /api/health`
- `GET /api/ready`
- `POST /api/dev/bootstrap-user`
- `GET /api/users/:userId/saves`
- `GET /api/users/me?userId=<id>`
- `POST /api/sessions`
- `GET /api/sessions/:sessionId`
- `POST /api/sessions/:sessionId/turns`
- `POST /api/sessions/:sessionId/finalize`
- `DELETE /api/sessions/:sessionId`
- `GET /api/ops-console/overview`
- `GET /api/ops-console/pipelines`
- `GET /api/ops-console/releases`
- `GET /api/ops-console/deployments`

下一步要补的是：

- 正式 JWT 登录鉴权
- 用户体系收口
- 世界模板和自定义世界上传
- 服务端 LLM 编排
- 运维控制台前端与 Jenkins 集成

## 关于“放在 pgAdmin 里面”

不建议把流水线控制台真的塞进 `pgAdmin`。

更合理的做法是：

- `pgAdmin` 继续只负责数据库管理
- 项目自己提供一个独立的 `ops console`
- 这个 `ops console` 通过后端接口对接 Jenkins、提交记录、构建记录和版本信息

这样后面才能稳定支持：

- 一键部署
- 提交记录查看
- 构建状态和时长
- 版本迭代信息
- 回滚和审计

## 关键文件

- [config/local-stack.env.example](/Users/drago/Downloads/interactive-narrative-tavern/config/local-stack.env.example:1)
- [prisma/schema.prisma](/Users/drago/Downloads/interactive-narrative-tavern/prisma/schema.prisma:1)
- [apps/api/src/main.ts](/Users/drago/Downloads/interactive-narrative-tavern/apps/api/src/main.ts:1)
- [apps/api/src/app.module.ts](/Users/drago/Downloads/interactive-narrative-tavern/apps/api/src/app.module.ts:1)
- [infra/docker-compose.yml](/Users/drago/Downloads/interactive-narrative-tavern/infra/docker-compose.yml:1)
- [scripts/render-stack-config.sh](/Users/drago/Downloads/interactive-narrative-tavern/scripts/render-stack-config.sh:1)
- [scripts/stack-deploy.sh](/Users/drago/Downloads/interactive-narrative-tavern/scripts/stack-deploy.sh:1)
- [scripts/stack-stop.sh](/Users/drago/Downloads/interactive-narrative-tavern/scripts/stack-stop.sh:1)
- [scripts/stack-status.sh](/Users/drago/Downloads/interactive-narrative-tavern/scripts/stack-status.sh:1)
- [docs/local-docker-services.md](/Users/drago/Downloads/interactive-narrative-tavern/docs/local-docker-services.md:1)
- [docs/api-local-setup.md](/Users/drago/Downloads/interactive-narrative-tavern/docs/api-local-setup.md:1)
- [docs/ops-console-plan.md](/Users/drago/Downloads/interactive-narrative-tavern/docs/ops-console-plan.md:1)
- [docs/fullstack-project-plan.md](/Users/drago/Downloads/interactive-narrative-tavern/docs/fullstack-project-plan.md:1)

# Interactive Narrative Tavern

一个正在从“纯前端叙事原型”升级为“本地可部署全栈项目”的交互式文字 RPG。

当前仓库已经具备：

- React + Vite 前端
- 本地 Docker 基础设施
- Prisma 数据模型
- NestJS 风格 API 骨架
- PostgreSQL / Redis / MinIO 本地开发环境
- 运维控制台 API 占位模块

## 当前架构

本地开发环境分为这几层：

- `src/`: 现有前端应用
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
- 写入 ops-console 示例数据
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

### 6. 启动本地 API

```bash
npm run dev:api
```

### 7. 写入运维控制台示例数据

```bash
npm run seed:ops-console --prefix apps/api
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

当前 API 还处在骨架阶段，已经具备：

- NestJS 启动结构
- Prisma 连接 PostgreSQL
- 健康检查接口
- 用户模块占位接口
- 存档模块占位接口

已验证可用的接口：

- `GET /api/health`
- `GET /api/ready`
- `GET /api/users/me`
- `GET /api/sessions`
- `GET /api/ops-console/overview`
- `GET /api/ops-console/pipelines`
- `GET /api/ops-console/releases`
- `GET /api/ops-console/deployments`

其中 `users` 和 `sessions` 目前还是占位响应，下一步要补的是：

- 登录鉴权
- 用户体系
- 角色创建
- 存档创建和继续
- 回合提交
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

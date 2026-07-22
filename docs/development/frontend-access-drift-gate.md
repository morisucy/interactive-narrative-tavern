# 前端访问映射漂移门禁

`npm run test:access-drift` 在不启动数据库或 Java 服务的情况下，核对 Player Web 与 Admin Console 的访问声明。

门禁以 `config/frontend-access-contract.json` 为前端机器可读清单，并交叉验证：

- Java `PermissionCatalog` 中的稳定 Permission；
- Controller 上可静态提取的 `@SaCheckPermission`；每个 Java endpoint 必须恰好声明一个访问策略的完整性由同一 CI 中的 `OpenApiContractTest` 强制执行；
- 已提交的 Java OpenAPI 路径和 HTTP 方法；
- Flyway 迁移执行到最新版本后的 Client Menu code、path 和 required Permission；
- Admin 路由守卫、Sidebar 菜单入口和 Player 路径；
- 前端源码中静态可识别的受保护 `/api/v1` 调用及其所属 surface source。

以下情况会失败：未知 Permission、缺失或重复的 surface/menu/route/API 映射、无真实前端调用的孤儿 endpoint pattern、菜单与路由的路径或 Permission 不一致、action 使用清单未声明的 Permission、API 调用文件不属于声明的 surface source，以及 Java 受保护端点缺失于提交的 OpenAPI。

## 维护方式

新增或修改受保护页面时，在同一个变更中更新 `frontend-access-contract.json`：

1. 为新页面添加 surface，或在现有 surface 中增加 route、Permission 和 source。
2. 用精确到 HTTP method 的 endpoint pattern 覆盖新增调用；不要用跨工作区的宽泛 pattern。
3. 同步 Java Controller Permission、Flyway Client Menu 和 OpenAPI 生成物。
4. 运行 `npm run test:access-drift`；涉及 Java 契约变化时继续运行 `npm run openapi:check`。

菜单只控制入口展示。门禁验证菜单与页面投影一致，但安全授权仍由 Java endpoint 的 Permission 强制执行。

尚未被前端调用的 backend-only 受保护端点仍会校验 PermissionCatalog 和 OpenAPI，但不会被迫虚构 frontend surface owner；一旦前端开始调用，未映射调用会立即失败。

## 边界

这是快速静态门禁，不替代带 PostgreSQL 的 `OpenApiContractTest`、角色组合集成测试或真实浏览器 E2E。

当前提取器明确支持以下源码形态：

- Java Controller 的 `@GetMapping` 等五类常用 mapping，可带空参数、单一路径或 `value = "..."`，Permission 必须通过 `PermissionCatalog.CONSTANT` 写在同一方法的 `@SaCheckPermission` 中；
- Flyway 中按现有字段顺序写入的 `ClientMenu`、按 id 更新/删除菜单，以及更新 Permission code 时的外键级联结果；
- 前端生成客户端的 `javaApi.GET/POST/PUT/PATCH/DELETE` 固定模板路径，以及现有 `apiRequest`/`fetch` 模板路径。

它不解释任意 Java 元编程、自定义组合注解、动态 SQL、运行时拼接的 endpoint，也不构建跨文件 import/call graph；它能证明调用定义文件属于声明的 surface，不能证明某个页面运行时只会调用这些文件。引入新语法前必须先扩展提取器并添加对应的正例和失败负例；动态拼接且无法静态还原的新 API 调用应优先改成生成客户端的固定模板路径。门禁对自己无法识别的语法不应被当作完整性证明。

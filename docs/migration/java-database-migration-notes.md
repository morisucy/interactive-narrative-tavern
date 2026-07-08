# Java 数据库迁移归属说明

## 结论

Phase 0.5 之后，Java/Flyway 是数据库 schema 的唯一迁移入口。Prisma schema 保留为历史参考和字段核对材料，但不再参与 Java runtime、本地部署、smoke 或切流流程。

## 执行入口

统一使用：

```bash
bash scripts/db-migrate-java.sh config/local-stack.env
```

该脚本读取本地栈配置，组装 JDBC URL，并执行 `apps/server-java/src/main/resources/db/migration` 下的 Flyway SQL。

## 迁移文件规则

- `V1__baseline_from_prisma_schema.sql` 固化当前 schema baseline。
- 后续变更按 Flyway 版本递增，例如 `V2__auth_session_access_token_expires_at.sql`。
- 新增表、列、枚举、索引、约束都必须通过 SQL migration 提交。
- 不允许通过 ORM 自动同步 schema。

## NestJS 关系

- NestJS 后台在迁移期间可以作为行为参考。
- `apps/api/prisma/schema.prisma` 可以用于字段核对。
- Java 迁移执行命令不得调用 Prisma push。
- Phase 7 移动或删除 `apps/api` 前，必须确认 Java/Flyway 空库和已有库验证都通过。

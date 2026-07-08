# Java 后台 Phase 4 内容与上传迁移实施计划

> **给 agentic worker 的要求：** 实施本计划时必须使用 `superpowers:subagent-driven-development`（推荐）或 `superpowers:executing-plans`。所有步骤使用 checkbox（`- [ ]`）追踪。

**目标：** 迁移世界模板、custom world 上传、上传状态查询、用户头像上传和 MinIO 文件能力，让内容相关接口从 NestJS 切到 Java 后台。

**架构：** 世界模板使用 MyBatis XML 访问 `"WorldTemplate"`，公共列表使用 Redis 短缓存；上传使用 Spring multipart 和 MinIO Java SDK，上传结果写入 `"CustomWorldUpload"`，头像写回 `"PlayerProfile"."avatarUrl"`。权限继续使用 Phase 1 的 `RequestUserContext`，公开世界模板列表不要求认证，私有/未公开模板详情只允许 owner 访问。

**技术栈：** Java 21、Spring Boot 3、Spring MVC multipart、MyBatis Plus、PostgreSQL JSONB、Redis、MinIO Java SDK、Jackson。

## 全局约束

- 本计划必须在 Phase 0、Phase 1、Phase 2 已完成后执行。
- 不删除 `apps/api`；NestJS 继续作为行为参考。
- `/api/world-templates` 列表为公开接口，不要求 Bearer token。
- `/api/world-templates/:id` 允许匿名访问 PUBLIC/OFFICIAL 模板，PRIVATE/UNLISTED 只允许 owner 访问。
- 创建、更新、删除世界模板必须认证。
- 世界模板更新和删除只允许 owner 或 ADMIN。
- 删除世界模板必须软删除：`status=ARCHIVED`。
- 公共世界模板列表缓存 TTL 保持 10 分钟。
- custom world 上传 bucket 保持 `custom-worlds`。
- avatar 上传 bucket 保持 `avatars`。
- avatar 文件必须是 image MIME，最大 2MB。
- custom world 上传允许 multipart `file` 或 JSON body `text` 二选一。
- custom world JSON 解析成功状态为 `PARSED`，解析失败状态为 `FAILED`，并写入 `failureReason`。
- 所有 JSONB 写入必须 `CAST(#{...} AS jsonb)`。
- 所有 PostgreSQL PascalCase 表名和 camelCase 字段必须显式双引号。
- 如果 `.kiro/` 作为无关未跟踪目录存在，不要触碰它。

---

## 文件结构

新增 Java 文件：

- `apps/server-java/src/main/java/com/intavern/content/api/WorldTemplateController.java`：世界模板接口。
- `apps/server-java/src/main/java/com/intavern/content/api/dto/CreateWorldTemplateRequest.java`：创建模板请求。
- `apps/server-java/src/main/java/com/intavern/content/api/dto/UpdateWorldTemplateRequest.java`：更新模板请求。
- `apps/server-java/src/main/java/com/intavern/content/api/dto/QueryWorldTemplateRequest.java`：列表查询参数。
- `apps/server-java/src/main/java/com/intavern/content/api/vo/WorldTemplatePayload.java`：模板响应。
- `apps/server-java/src/main/java/com/intavern/content/api/vo/WorldTemplateListResponse.java`：模板分页响应。
- `apps/server-java/src/main/java/com/intavern/content/api/vo/DeleteWorldTemplateResponse.java`：删除响应。
- `apps/server-java/src/main/java/com/intavern/content/persistence/WorldTemplateMapper.java`：模板 mapper。
- `apps/server-java/src/main/java/com/intavern/content/persistence/record/WorldTemplateRecord.java`：模板记录。
- `apps/server-java/src/main/java/com/intavern/content/service/WorldTemplateService.java`：模板业务服务。
- `apps/server-java/src/main/resources/mapper/content/WorldTemplateMapper.xml`：显式 SQL。
- `apps/server-java/src/main/java/com/intavern/storage/config/StorageProperties.java`：MinIO 配置。
- `apps/server-java/src/main/java/com/intavern/storage/service/MinioStorageService.java`：MinIO 文件服务。
- `apps/server-java/src/main/java/com/intavern/upload/api/UploadsController.java`：上传接口。
- `apps/server-java/src/main/java/com/intavern/upload/api/vo/CustomWorldUploadPayload.java`：上传响应。
- `apps/server-java/src/main/java/com/intavern/upload/persistence/CustomWorldUploadMapper.java`：上传记录 mapper。
- `apps/server-java/src/main/java/com/intavern/upload/persistence/record/CustomWorldUploadRecord.java`：上传记录。
- `apps/server-java/src/main/java/com/intavern/upload/service/CustomWorldUploadService.java`：custom world 上传服务。
- `apps/server-java/src/main/resources/mapper/upload/CustomWorldUploadMapper.xml`：上传 SQL。

修改 Java 文件：

- `apps/server-java/pom.xml`：增加 MinIO Java SDK。
- `apps/server-java/src/main/resources/application.yml`：增加 multipart 和 storage 配置。
- `apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java`：增加内容和上传错误码。
- `apps/server-java/src/main/java/com/intavern/user/api/UserController.java`：补齐 `POST /api/users/me/avatar`。
- `apps/server-java/src/main/java/com/intavern/user/service/UserService.java`：实现头像上传。
- `config/local-stack.env.example`：补齐 Java storage env。
- `scripts/render-stack-config.sh`：渲染 Java storage env。

新增测试：

- `apps/server-java/src/test/java/com/intavern/content/service/WorldTemplateServiceTest.java`
- `apps/server-java/src/test/java/com/intavern/content/api/WorldTemplateControllerTest.java`
- `apps/server-java/src/test/java/com/intavern/storage/service/MinioStorageServiceTest.java`
- `apps/server-java/src/test/java/com/intavern/upload/service/CustomWorldUploadServiceTest.java`
- `apps/server-java/src/test/java/com/intavern/upload/api/UploadsControllerTest.java`
- `apps/server-java/src/test/java/com/intavern/user/api/UserAvatarControllerTest.java`

---

## Task 1：依赖、配置和错误码

**文件：**

- 修改：`apps/server-java/pom.xml`
- 修改：`apps/server-java/src/main/resources/application.yml`
- 修改：`apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java`
- 新增：`apps/server-java/src/main/java/com/intavern/storage/config/StorageProperties.java`
- 修改：`config/local-stack.env.example`
- 修改：`scripts/render-stack-config.sh`

**接口：**

- 消费：Phase 0 配置渲染、Phase 1 认证上下文。
- 产出：后续上传和模板任务可使用 storage 配置和错误码。

- [ ] **Step 1：增加 MinIO 依赖**

`apps/server-java/pom.xml` 增加：

```xml
<minio.version>8.5.12</minio.version>
```

```xml
<dependency>
  <groupId>io.minio</groupId>
  <artifactId>minio</artifactId>
  <version>${minio.version}</version>
</dependency>
```

- [ ] **Step 2：增加配置**

`application.yml` 增加：

```yaml
spring:
  servlet:
    multipart:
      max-file-size: 10MB
      max-request-size: 10MB

intavern:
  storage:
    endpoint: ${MINIO_ENDPOINT:127.0.0.1}
    port: ${MINIO_PORT:9000}
    access-key: ${MINIO_ACCESS_KEY:minioadmin}
    secret-key: ${MINIO_SECRET_KEY:minioadmin123}
    use-ssl: ${MINIO_USE_SSL:false}
    custom-worlds-bucket: ${MINIO_CUSTOM_WORLDS_BUCKET:custom-worlds}
    avatars-bucket: ${MINIO_AVATARS_BUCKET:avatars}
```

- [ ] **Step 3：定义 `StorageProperties`**

```java
@ConfigurationProperties(prefix = "intavern.storage")
public record StorageProperties(
    String endpoint,
    int port,
    String accessKey,
    String secretKey,
    boolean useSsl,
    String customWorldsBucket,
    String avatarsBucket
) {}
```

- [ ] **Step 4：增加错误码**

`ErrorCode.java` 增加：

```java
WORLD_TEMPLATE_NOT_FOUND(404, "WORLD_TEMPLATE_NOT_FOUND", "世界模板不存在"),
WORLD_TEMPLATE_FORBIDDEN(403, "WORLD_TEMPLATE_FORBIDDEN", "无权访问该世界模板"),
WORLD_TEMPLATE_INVALID(400, "WORLD_TEMPLATE_INVALID", "世界模板参数不合法"),
UPLOAD_INVALID_REQUEST(400, "UPLOAD_INVALID_REQUEST", "上传请求不合法"),
UPLOAD_NOT_FOUND(404, "UPLOAD_NOT_FOUND", "上传记录不存在"),
UPLOAD_FORBIDDEN(403, "UPLOAD_FORBIDDEN", "无权访问该上传记录"),
UPLOAD_PARSE_FAILED(400, "UPLOAD_PARSE_FAILED", "上传内容解析失败"),
AVATAR_INVALID_FILE(400, "AVATAR_INVALID_FILE", "头像文件不合法");
```

- [ ] **Step 5：同步本地环境变量**

`config/local-stack.env.example` 增加：

```dotenv
MINIO_ENDPOINT=127.0.0.1
MINIO_PORT=9000
MINIO_ACCESS_KEY=minioadmin
MINIO_SECRET_KEY=minioadmin123
MINIO_USE_SSL=false
MINIO_CUSTOM_WORLDS_BUCKET=custom-worlds
MINIO_AVATARS_BUCKET=avatars
```

`scripts/render-stack-config.sh` 渲染 `apps/server-java/.env` 时写入这些变量。

- [ ] **Step 6：运行编译**

执行：

```bash
mvn -f apps/server-java/pom.xml -DskipTests compile
```

预期：编译通过。

- [ ] **Step 7：提交**

```bash
git add apps/server-java/pom.xml apps/server-java/src/main/resources/application.yml apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java apps/server-java/src/main/java/com/intavern/storage/config/StorageProperties.java config/local-stack.env.example scripts/render-stack-config.sh
git commit -m "feat(java): add content upload config"
```

---

## Task 2：MinIO 文件服务

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/storage/service/MinioStorageService.java`
- 新增：`apps/server-java/src/test/java/com/intavern/storage/service/MinioStorageServiceTest.java`

**接口：**

- 消费：`StorageProperties`。
- 产出：`ensureBucket`、`uploadFile`、`getFileUrl`、`getPublicUrl`。

- [ ] **Step 1：写 public URL 测试**

```java
@Test
void buildsPublicUrlWithConfiguredProtocolHostAndPort() {
  StorageProperties properties = new StorageProperties("127.0.0.1", 9000, "ak", "sk", false, "custom-worlds", "avatars");
  MinioStorageService service = new MinioStorageService(properties, mockClient);

  String url = service.getPublicUrl("avatars", "user/1.png");

  assertThat(url).isEqualTo("http://127.0.0.1:9000/avatars/user/1.png");
}
```

- [ ] **Step 2：实现服务**

`MinioStorageService` 必须提供：

```java
void ensureBucket(String bucket);
String uploadFile(String bucket, String key, byte[] content, String contentType);
String getFileUrl(String bucket, String key, int expiresInSeconds);
String getPublicUrl(String bucket, String key);
```

实现规则：

- `ensureBucket` 不存在时创建 bucket。
- `uploadFile` 先确保 bucket，再 put object。
- `contentType` 非空时写 metadata `Content-Type`。
- `getFileUrl` 使用 presigned GET URL，默认过期 3600 秒。
- `getPublicUrl` 使用 `http` 或 `https` 拼接 endpoint、port、bucket、key。

- [ ] **Step 3：运行测试**

```bash
mvn -f apps/server-java/pom.xml -Dtest=MinioStorageServiceTest test
```

预期：全部通过。

- [ ] **Step 4：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/storage/service apps/server-java/src/test/java/com/intavern/storage/service
git commit -m "feat(java): add minio storage service"
```

---

## Task 3：世界模板列表、详情、创建、更新、删除

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/content/api/*.java`
- 新增：`apps/server-java/src/main/java/com/intavern/content/persistence/*.java`
- 新增：`apps/server-java/src/main/resources/mapper/content/WorldTemplateMapper.xml`
- 新增：`apps/server-java/src/main/java/com/intavern/content/service/WorldTemplateService.java`
- 新增测试：`apps/server-java/src/test/java/com/intavern/content/**/*.java`

**接口：**

- 消费：`RequestUserContext`、Redis、`JsonCodec`。
- 产出：`/api/world-templates` 全套接口。

- [ ] **Step 1：定义 DTO 和 VO**

创建请求 DTO：

```java
public record QueryWorldTemplateRequest(String type, String search, Integer page, Integer limit) {}
public record CreateWorldTemplateRequest(String type, String name, String theme, String sourceText, Map<String, Object> configJson, String visibility) {}
public record UpdateWorldTemplateRequest(String name, String theme, String sourceText, Map<String, Object> configJson, String visibility) {}
```

响应：

```java
public record WorldTemplatePayload(String id, String type, String name, String theme, Object configJson, String visibility, String moderationStatus, int versionNo, CreatorPayload createdBy, Instant createdAt, Instant updatedAt) {}
public record CreatorPayload(String id, String nickname) {}
public record WorldTemplateListResponse(List<WorldTemplatePayload> items, Pagination pagination) {}
public record Pagination(int page, int limit, int total, int totalPages) {}
public record DeleteWorldTemplateResponse(boolean ok, String id) {}
```

- [ ] **Step 2：实现公开列表 SQL**

`WorldTemplateMapper.xml` 列表 where：

```xml
WHERE w."status" != 'ARCHIVED'
  AND (w."visibility" = CAST('PUBLIC' AS "WorldVisibility") OR w."visibility" = CAST('OFFICIAL' AS "WorldVisibility"))
  AND w."moderationStatus" = CAST('APPROVED' AS "ModerationStatus")
```

搜索条件：

```xml
<if test="search != null and search != ''">
  AND (w."name" ILIKE CONCAT('%', #{search}, '%') OR w."theme" ILIKE CONCAT('%', #{search}, '%'))
</if>
```

排序：

```xml
ORDER BY w."createdAt" DESC
```

- [ ] **Step 3：实现服务规则**

`WorldTemplateService` 规则：

- `page=max(1,page or 1)`。
- `limit=min(100,max(1,limit or 20))`。
- 无 `type/search` 时读写 Redis key：`world-templates:public:page<page>:limit<limit>`。
- 缓存 TTL 600 秒。
- 创建要求 `name`、`theme`、`type`、`configJson` 非空。
- `type=PRESET` 时 `moderationStatus=APPROVED`。
- 其他类型默认 `moderationStatus=PENDING`。
- update/delete 后调用 `redis.delPattern("world-templates:public:*")`。
- update/delete 时 owner 直接允许，非 owner 必须 `currentUser.isAdmin()`。

- [ ] **Step 4：实现 Controller**

路由：

```java
GET /api/world-templates
GET /api/world-templates/{id}
POST /api/world-templates
PATCH /api/world-templates/{id}
DELETE /api/world-templates/{id}
```

详情接口规则：

- 无 token 时只允许 PUBLIC/OFFICIAL。
- 有 token 但无效时按匿名处理。
- PRIVATE/UNLISTED 且非 owner 时抛 `WORLD_TEMPLATE_FORBIDDEN`。

- [ ] **Step 5：运行测试**

```bash
mvn -f apps/server-java/pom.xml -Dtest=WorldTemplateServiceTest,WorldTemplateControllerTest test
```

预期：全部通过。

- [ ] **Step 6：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/content apps/server-java/src/main/resources/mapper/content apps/server-java/src/test/java/com/intavern/content
git commit -m "feat(java): migrate world template APIs"
```

---

## Task 4：custom world 上传和状态查询

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/upload/api/UploadsController.java`
- 新增：`apps/server-java/src/main/java/com/intavern/upload/api/vo/CustomWorldUploadPayload.java`
- 新增：`apps/server-java/src/main/java/com/intavern/upload/persistence/*.java`
- 新增：`apps/server-java/src/main/resources/mapper/upload/CustomWorldUploadMapper.xml`
- 新增：`apps/server-java/src/main/java/com/intavern/upload/service/CustomWorldUploadService.java`
- 新增测试：`apps/server-java/src/test/java/com/intavern/upload/**/*.java`

**接口：**

- 消费：`MinioStorageService`、`RequestUserContext`、`JsonCodec`。
- 产出：`POST /api/uploads/custom-world`、`GET /api/uploads/{id}/status`。

- [ ] **Step 1：定义上传记录 SQL**

插入 SQL：

```xml
<insert id="insert">
  INSERT INTO "CustomWorldUpload" (
    "id", "userId", "sourceFileUrl", "sourceText", "parsedWorldJson",
    "status", "moderationStatus", "failureReason", "createdAt", "updatedAt"
  ) VALUES (
    #{id}, #{userId}, #{sourceFileUrl}, #{sourceText},
    CAST(#{parsedWorldJson} AS jsonb),
    CAST(#{status} AS "UploadStatus"),
    CAST(#{moderationStatus} AS "ModerationStatus"),
    #{failureReason},
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
  )
</insert>
```

当 `parsedWorldJson` 为 null 时，使用 `CAST(NULL AS jsonb)`。

- [ ] **Step 2：实现上传服务**

`CustomWorldUploadService.uploadCustomWorld(userId, fileBytes, fileName, text)`：

- `fileBytes` 和 `text` 都为空时抛 `UPLOAD_INVALID_REQUEST`。
- 内容来源优先 file，其次 text。
- 默认文件名 `custom-world.json`。
- object key：`<userId>/<currentTimeMillis>-<fileName>`。
- 上传 bucket：`storageProperties.customWorldsBucket()`。
- contentType 固定 `application/json`。
- 解析成功：`status=PARSED`，`parsedWorldJson=<JSON>`，`failureReason=null`。
- 解析失败：`status=FAILED`，`parsedWorldJson=null`，`failureReason=<异常 message>`。
- `moderationStatus=PENDING`。

- [ ] **Step 3：实现状态查询**

`getUploadStatus(id, currentUserId)`：

- 不存在抛 `UPLOAD_NOT_FOUND`。
- `record.userId != currentUserId` 抛 `UPLOAD_FORBIDDEN`。
- 返回完整 `CustomWorldUploadPayload`。

- [ ] **Step 4：实现 Controller**

`POST /api/uploads/custom-world` 同时支持：

- `multipart/form-data` 的 `file`。
- `application/json` 的 `{ "text": "..." }`。

`GET /api/uploads/{id}/status` 必须认证。

- [ ] **Step 5：运行测试**

```bash
mvn -f apps/server-java/pom.xml -Dtest=CustomWorldUploadServiceTest,UploadsControllerTest test
```

预期：全部通过。

- [ ] **Step 6：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/upload apps/server-java/src/main/resources/mapper/upload apps/server-java/src/test/java/com/intavern/upload
git commit -m "feat(java): migrate custom world uploads"
```

---

## Task 5：用户头像上传

**文件：**

- 修改：`apps/server-java/src/main/java/com/intavern/user/api/UserController.java`
- 修改：`apps/server-java/src/main/java/com/intavern/user/service/UserService.java`
- 新增测试：`apps/server-java/src/test/java/com/intavern/user/api/UserAvatarControllerTest.java`

**接口：**

- 消费：`MinioStorageService`、`StorageProperties`、`AuthUserMapper`。
- 产出：`POST /api/users/me/avatar`。

- [ ] **Step 1：写头像校验测试**

```java
@Test
void rejectsNonImageAvatar() throws Exception {
  RequestUserContext.set(new CurrentUser("user-1", "a@example.com", "USER", List.of()));
  MockMultipartFile file = new MockMultipartFile("file", "note.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8));

  mvc.perform(multipart("/api/users/me/avatar").file(file))
      .andExpect(status().isBadRequest())
      .andExpect(jsonPath("$.code").value("AVATAR_INVALID_FILE"));
}
```

- [ ] **Step 2：实现上传规则**

`UserService.uploadAvatar(userId, file)`：

- file 为空抛 `AVATAR_INVALID_FILE`。
- `contentType` 不以 `image/` 开头抛 `AVATAR_INVALID_FILE`。
- size 大于 `2 * 1024 * 1024` 抛 `AVATAR_INVALID_FILE`。
- object key：`<userId>/<currentTimeMillis>.<ext>`。
- bucket：`storageProperties.avatarsBucket()`。
- 上传后 public URL 写入 `"PlayerProfile"."avatarUrl"`。
- profile 不存在时创建，displayName 使用用户 nickname。
- 返回 `{ "avatarUrl": "<url>" }`。

- [ ] **Step 3：运行测试**

```bash
mvn -f apps/server-java/pom.xml -Dtest=UserAvatarControllerTest test
```

预期：全部通过。

- [ ] **Step 4：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/user apps/server-java/src/test/java/com/intavern/user/api/UserAvatarControllerTest.java
git commit -m "feat(java): migrate avatar upload"
```

---

## Task 6：Phase 4 集成验收

**文件：**

- 修改：无新增业务文件。

**接口：**

- 消费：Task 1-5 全部产物。
- 产出：内容和上传接口可在 Java 后台本地验证。

- [ ] **Step 1：运行测试**

```bash
mvn -f apps/server-java/pom.xml test
```

预期：全部 Java 测试通过。

- [ ] **Step 2：启动依赖和 Java 后台**

```bash
docker compose -f infra/docker-compose.yml up -d postgres redis minio create-bucket
bash scripts/db-migrate-java.sh config/local-stack.env
SPRING_PROFILES_ACTIVE=local mvn -f apps/server-java/pom.xml spring-boot:run
```

预期：`GET /api/health` 返回 `SUCCESS`。

- [ ] **Step 3：验证公开世界模板列表**

```bash
curl -sS 'http://127.0.0.1:3000/api/world-templates?page=1&limit=20'
```

预期：HTTP 200，响应 `code=SUCCESS`，`data.pagination.page=1`。

- [ ] **Step 4：验证 custom world 文本上传**

```bash
curl -sS http://127.0.0.1:3000/api/uploads/custom-world \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"text":"{\"title\":\"星尘边境\",\"theme\":\"space frontier\"}"}'
```

预期：`data.status=PARSED`，`data.parsedWorldJson.title=星尘边境`。

- [ ] **Step 5：验证头像上传**

```bash
curl -sS http://127.0.0.1:3000/api/users/me/avatar \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -F "file=@/tmp/avatar.png;type=image/png"
```

预期：`data.avatarUrl` 存在，`PlayerProfile.avatarUrl` 已更新。

- [ ] **Step 6：提交验收记录**

```bash
git status --short
git commit --allow-empty -m "test(java): verify content upload phase"
```

---

## 自查结果

- 设计覆盖：本计划覆盖世界模板公开列表、详情可见性、创建更新删除、custom world 上传、上传状态、头像上传、MinIO 基础能力。
- 暂缓内容：世界模板审核流、ModerationCase 处理和内容风控后台放到后续管理后台增强，不阻塞现有接口迁移。
- 安全修复：世界模板 update/delete 明确使用 owner/admin；上传状态明确校验 owner。
- 数据一致性：custom world JSON 解析成功和失败都落库，失败原因可查询。

---

## 执行交接

Plan complete and saved to `docs/superpowers/plans/2026-07-08-java-backend-phase4-content-upload.md`. Two execution options:

**1. Subagent-Driven（推荐）** - 每个 task 派发一个新 subagent，我在 task 之间 review。

**2. Inline Execution** - 在当前会话里使用 `superpowers:executing-plans` 执行，按 task 批量推进。

建议执行顺序：Phase 0 → Phase 1 → Phase 2 → Phase 3 → Phase 4。

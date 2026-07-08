# Java 后台 Phase 2 会话与存档迁移实施计划

> **给 agentic worker 的要求：** 实施本计划时必须使用 `superpowers:subagent-driven-development`（推荐）或 `superpowers:executing-plans`。所有步骤使用 checkbox（`- [ ]`）追踪。

**目标：** 在 Phase 1 认证能力之上迁移游戏会话和存档持久化接口，让 Java 后台接管前端当前使用的创建存档、追加回合、结束存档、读取存档列表、读取详情和删除存档链路。

**架构：** 本计划继续以现有 Prisma/PostgreSQL schema 为数据库契约，Java 使用 MyBatis XML 显式 SQL 操作 `"WorldTemplate"`、`"Character"`、`"GameSession"`、`"GameTurn"`。Controller 不信任前端 body 里的 `userId`，所有写入都使用 Phase 1 认证上下文里的当前用户 id；`/api/users/:userId/saves` 从 Phase 1 的过渡空列表改为真实 `GameSession` 查询。

**技术栈：** Java 21、Spring Boot 3、Maven、MyBatis Plus、PostgreSQL JSONB、Jackson、React/Vite、TypeScript。

## 全局约束

- 本计划必须在 Phase 0 和 Phase 1 已完成后执行。
- 不删除 `apps/api`；NestJS 继续作为行为参考。
- 本计划不迁移 LLM 生成接口：`POST /api/sessions/:sessionId/generate-turn` 和 `POST /api/sessions/:sessionId/generate-turn-stream` 留给 Phase 3。
- 本计划不迁移额度扣减：`QuotaGuard`、`QuotaService.incrementUsage` 留给 Phase 3。
- 本计划不迁移审计日志：`SESSION_DELETE` 审计写入留给审计模块迁移。
- Java Controller 必须从 `RequestUserContext.require()` 获取当前用户，不信任 body 中的 `userId`。
- 所有 PostgreSQL PascalCase 表名和 camelCase 字段必须显式双引号。
- 所有 JSON 字段写入 PostgreSQL 时必须 `CAST(#{...} AS jsonb)`。
- `page` 最小值为 1；`limit` 最小值为 1，最大值为 100；`turnLimit` 最大值为 200。
- `/api/users/:userId/saves` 和 `/api/sessions/user/:userId` 必须共享同一个列表服务方法。
- 如果 `.kiro/` 作为无关未跟踪目录存在，不要触碰它。

---

## 依赖输入

Phase 1 必须已经提供：

- `RequestUserContext`
- `CurrentUser`
- `BearerAuthInterceptor`
- `AuthService.authenticateAccessToken`
- `ApiResponse`
- `BusinessException`
- `ErrorCode`
- `EntityIdGenerator`
- `UserController`

本计划会修改 `UserController.listSaves`，让它从过渡空列表切换到真实 `GameSessionService.listUserSessions`。

## 文件结构

新增 Java 文件：

- `apps/server-java/src/main/java/com/intavern/common/json/JsonCodec.java`：统一 JSON 序列化、反序列化和数组兜底。
- `apps/server-java/src/main/java/com/intavern/session/api/GameSessionController.java`：`/api/sessions/*` 控制器。
- `apps/server-java/src/main/java/com/intavern/session/api/dto/SessionSetupRequest.java`：创建会话的角色和世界设定。
- `apps/server-java/src/main/java/com/intavern/session/api/dto/SessionAttributeRequest.java`：属性结构。
- `apps/server-java/src/main/java/com/intavern/session/api/dto/SessionOptionRequest.java`：选项结构。
- `apps/server-java/src/main/java/com/intavern/session/api/dto/CreateSessionRequest.java`：创建会话请求。
- `apps/server-java/src/main/java/com/intavern/session/api/dto/CreateTurnRequest.java`：追加回合请求。
- `apps/server-java/src/main/java/com/intavern/session/api/dto/FinalizeSessionRequest.java`：结束会话请求。
- `apps/server-java/src/main/java/com/intavern/session/api/vo/PersistedSessionSummary.java`：存档列表项。
- `apps/server-java/src/main/java/com/intavern/session/api/vo/PersistedSessionDetail.java`：存档详情。
- `apps/server-java/src/main/java/com/intavern/session/api/vo/PersistedSessionTurn.java`：回合响应。
- `apps/server-java/src/main/java/com/intavern/session/api/vo/SessionCharacterPayload.java`：详情里的角色响应。
- `apps/server-java/src/main/java/com/intavern/session/api/vo/SessionWorldPayload.java`：详情里的世界响应。
- `apps/server-java/src/main/java/com/intavern/session/api/vo/UserSessionListResponse.java`：分页列表响应。
- `apps/server-java/src/main/java/com/intavern/session/api/vo/DeleteSessionResponse.java`：删除响应。
- `apps/server-java/src/main/java/com/intavern/session/domain/WorldTemplateDraft.java`：创建或复用世界模板的输入。
- `apps/server-java/src/main/java/com/intavern/session/domain/CreateSessionCommand.java`：服务层创建命令。
- `apps/server-java/src/main/java/com/intavern/session/domain/CreateTurnCommand.java`：服务层追加回合命令。
- `apps/server-java/src/main/java/com/intavern/session/domain/FinalizeSessionCommand.java`：服务层结束命令。
- `apps/server-java/src/main/java/com/intavern/session/persistence/GameSessionMapper.java`：会话 mapper。
- `apps/server-java/src/main/java/com/intavern/session/persistence/record/WorldTemplateRecord.java`：世界模板记录。
- `apps/server-java/src/main/java/com/intavern/session/persistence/record/CharacterRecord.java`：角色记录。
- `apps/server-java/src/main/java/com/intavern/session/persistence/record/GameSessionRecord.java`：会话记录。
- `apps/server-java/src/main/java/com/intavern/session/persistence/record/GameTurnRecord.java`：回合记录。
- `apps/server-java/src/main/java/com/intavern/session/persistence/record/SessionSummaryRecord.java`：列表查询记录。
- `apps/server-java/src/main/java/com/intavern/session/service/GameSessionService.java`：会话业务服务。
- `apps/server-java/src/main/java/com/intavern/session/service/WorldTemplateService.java`：世界模板复用和创建。
- `apps/server-java/src/main/java/com/intavern/session/service/SessionResponseMapper.java`：数据库 record 到前端 VO 的映射。
- `apps/server-java/src/main/resources/mapper/session/GameSessionMapper.xml`：显式 SQL。

修改 Java 文件：

- `apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java`：增加会话错误码。
- `apps/server-java/src/main/java/com/intavern/user/api/UserController.java`：`/api/users/:userId/saves` 改为真实查询。
- `apps/server-java/src/main/java/com/intavern/user/service/UserService.java`：删除 Phase 1 过渡空列表逻辑或改为调用 `GameSessionService`。

新增 Java 测试：

- `apps/server-java/src/test/java/com/intavern/common/json/JsonCodecTest.java`
- `apps/server-java/src/test/java/com/intavern/session/service/WorldTemplateServiceTest.java`
- `apps/server-java/src/test/java/com/intavern/session/service/GameSessionServiceTest.java`
- `apps/server-java/src/test/java/com/intavern/session/service/SessionResponseMapperTest.java`
- `apps/server-java/src/test/java/com/intavern/session/api/GameSessionControllerTest.java`
- `apps/server-java/src/test/java/com/intavern/user/api/UserSavesControllerTest.java`

前端修改：

- 不修改前端业务调用路径；Phase 1 的 envelope 兼容已经让 `src/services/sessionPersistence.ts` 可以直接接收 Java `ApiResponse<T>`。
- 新增 `src/services/__tests__/sessionPersistence.java-backend.test.ts`：验证 session persistence 仍读取解包后的 `PersistedSessionDetail`。

---

## Task 1：错误码和 JSON 基础能力

**文件：**

- 修改：`apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java`
- 新增：`apps/server-java/src/main/java/com/intavern/common/json/JsonCodec.java`
- 新增：`apps/server-java/src/test/java/com/intavern/common/json/JsonCodecTest.java`

**接口：**

- 消费：Phase 0 的 `ErrorCode` 和 Spring Boot Jackson `ObjectMapper`。
- 产出：后续 mapper/service 可使用 `JsonCodec.toJson`、`JsonCodec.arrayOrEmpty`、`JsonCodec.stringArrayOrEmpty`。

- [ ] **Step 1：增加会话错误码**

在 `ErrorCode.java` 增加以下枚举项：

```java
SESSION_NOT_FOUND(404, "SESSION_NOT_FOUND", "会话不存在"),
SESSION_FORBIDDEN(403, "SESSION_FORBIDDEN", "只能访问自己的会话"),
SESSION_INVALID_REQUEST(400, "SESSION_INVALID_REQUEST", "会话请求参数不合法"),
SESSION_TURN_CONFLICT(409, "SESSION_TURN_CONFLICT", "会话回合号冲突，请重新加载后再试"),
WORLD_TEMPLATE_INVALID(400, "WORLD_TEMPLATE_INVALID", "世界模板参数不合法");
```

- [ ] **Step 2：写 JSON 测试**

创建 `JsonCodecTest.java`：

```java
@Test
void serializesObjectToJsonAndReadsArrayFallback() {
  JsonCodec codec = new JsonCodec(new ObjectMapper().findAndRegisterModules());
  String json = codec.toJson(List.of(Map.of("id", "strength", "value", 7)));

  List<Map<String, Object>> array = codec.arrayOrEmpty(json);

  assertThat(json).contains("strength");
  assertThat(array).hasSize(1);
  assertThat(array.get(0)).containsEntry("id", "strength");
}

@Test
void returnsEmptyArrayForNullAndInvalidJson() {
  JsonCodec codec = new JsonCodec(new ObjectMapper().findAndRegisterModules());

  assertThat(codec.arrayOrEmpty(null)).isEmpty();
  assertThat(codec.arrayOrEmpty("{\"not\":\"array\"}")).isEmpty();
  assertThat(codec.arrayOrEmpty("broken-json")).isEmpty();
}
```

- [ ] **Step 3：实现 `JsonCodec`**

`JsonCodec.java`：

```java
package com.intavern.common.json;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class JsonCodec {
  private static final TypeReference<List<Map<String, Object>>> OBJECT_ARRAY =
      new TypeReference<>() {};
  private static final TypeReference<List<String>> STRING_ARRAY =
      new TypeReference<>() {};

  private final ObjectMapper objectMapper;

  public JsonCodec(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  public String toJson(Object value) {
    if (value == null) {
      return null;
    }
    try {
      return objectMapper.writeValueAsString(value);
    } catch (Exception ex) {
      throw new IllegalArgumentException("Failed to serialize JSON value", ex);
    }
  }

  public List<Map<String, Object>> arrayOrEmpty(String json) {
    if (json == null || json.isBlank()) {
      return List.of();
    }
    try {
      List<Map<String, Object>> parsed = objectMapper.readValue(json, OBJECT_ARRAY);
      return parsed == null ? List.of() : parsed;
    } catch (Exception ex) {
      return List.of();
    }
  }

  public List<String> stringArrayOrEmpty(String json) {
    if (json == null || json.isBlank()) {
      return List.of();
    }
    try {
      List<String> parsed = objectMapper.readValue(json, STRING_ARRAY);
      return parsed == null ? List.of() : parsed;
    } catch (Exception ex) {
      return List.of();
    }
  }

  public Object objectOrNull(String json) {
    if (json == null || json.isBlank()) {
      return null;
    }
    try {
      return objectMapper.readValue(json, Object.class);
    } catch (Exception ex) {
      return null;
    }
  }
}
```

- [ ] **Step 4：运行基础测试**

执行：

```bash
mvn -f apps/server-java/pom.xml -Dtest=JsonCodecTest test
```

预期：全部通过。

- [ ] **Step 5：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java apps/server-java/src/main/java/com/intavern/common/json apps/server-java/src/test/java/com/intavern/common/json
git commit -m "feat(java): add session error codes and json codec"
```

---

## Task 2：会话 DTO、VO 和响应映射

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/session/api/dto/*.java`
- 新增：`apps/server-java/src/main/java/com/intavern/session/api/vo/*.java`
- 新增：`apps/server-java/src/main/java/com/intavern/session/persistence/record/*.java`
- 新增：`apps/server-java/src/main/java/com/intavern/session/service/SessionResponseMapper.java`
- 新增：`apps/server-java/src/test/java/com/intavern/session/service/SessionResponseMapperTest.java`

**接口：**

- 消费：`JsonCodec`。
- 产出：与 `src/types/index.ts` 的 `PersistedSessionSummary`、`PersistedSessionDetail`、`PersistedSessionTurn` 一致的 Java VO。

- [ ] **Step 1：定义请求 DTO**

创建 `SessionSetupRequest.java`：

```java
package com.intavern.session.api.dto;

import jakarta.validation.constraints.NotBlank;

public record SessionSetupRequest(
    @NotBlank String playerName,
    @NotBlank String playerClass,
    String playerBio,
    @NotBlank String worldType,
    String age,
    String gender,
    String personality,
    String origin
) {}
```

创建 `SessionAttributeRequest.java` 和 `SessionOptionRequest.java`：

```java
public record SessionAttributeRequest(String id, int value, Boolean isBreakthrough) {}
public record SessionOptionRequest(String text, java.util.Map<String, Integer> impact) {}
```

创建 `CreateSessionRequest.java`：

```java
public record CreateSessionRequest(
    String userId,
    @Valid SessionSetupRequest setup,
    java.util.List<SessionAttributeRequest> attributes,
    java.util.List<String> talents,
    String storyText,
    java.util.List<SessionOptionRequest> pendingOptions,
    String pendingEvent,
    java.util.Map<String, Object> customWorldConfig,
    String modelProvider,
    String modelName
) {}
```

`userId` 保留为兼容字段，Controller 不使用它。

创建 `CreateTurnRequest.java`：

```java
public record CreateTurnRequest(
    @NotBlank String userActionType,
    String userActionText,
    @NotBlank String storyText,
    java.util.Map<String, Object> randomEvent,
    java.util.Map<String, Integer> scoreChanges,
    java.util.Map<String, Boolean> breakthroughFlags,
    java.util.List<SessionOptionRequest> options,
    java.util.List<SessionAttributeRequest> attributesBefore,
    java.util.List<SessionAttributeRequest> attributesAfter,
    String requestTraceId,
    java.util.Map<String, Object> rawLlmResponse,
    String promptVersion,
    String pendingEvent
) {}
```

创建 `FinalizeSessionRequest.java`：

```java
public record FinalizeSessionRequest(
    @NotBlank String finalTitle,
    @NotBlank String finalComment,
    java.util.List<SessionAttributeRequest> currentAttributes
) {}
```

- [ ] **Step 2：定义响应 VO**

`PersistedSessionSummary.java`：

```java
public record PersistedSessionSummary(
    String sessionId,
    String characterId,
    String characterName,
    String playerClass,
    String playerBio,
    String age,
    String gender,
    String personality,
    String origin,
    String worldName,
    String worldType,
    java.time.Instant updatedAt,
    int roundCount,
    boolean isFinished,
    String finalTitle,
    String finalComment,
    String pendingEvent,
    java.util.List<java.util.Map<String, Object>> pendingOptions,
    java.util.List<java.util.Map<String, Object>> currentAttributes,
    java.util.List<String> talents,
    Object customWorldConfig
) {}
```

`PersistedSessionDetail.java`：

```java
public record PersistedSessionDetail(
    String sessionId,
    String status,
    int roundCount,
    java.util.List<java.util.Map<String, Object>> currentAttributes,
    java.util.List<java.util.Map<String, Object>> pendingOptions,
    String pendingEvent,
    String finalTitle,
    String finalComment,
    String modelProvider,
    String modelName,
    java.time.Instant startedAt,
    java.time.Instant endedAt,
    java.time.Instant updatedAt,
    int turnTotal,
    SessionCharacterPayload character,
    SessionWorldPayload world,
    java.util.List<PersistedSessionTurn> turns
) {}
```

`PersistedSessionTurn.java`：

```java
public record PersistedSessionTurn(
    String id,
    int turnNo,
    String userActionType,
    String userActionText,
    String storyText,
    java.util.List<java.util.Map<String, Object>> options,
    Object randomEvent,
    Object scoreChanges,
    Object breakthroughFlags,
    java.util.List<java.util.Map<String, Object>> attributesBefore,
    java.util.List<java.util.Map<String, Object>> attributesAfter,
    java.time.Instant createdAt
) {}
```

- [ ] **Step 3：定义 record**

`SessionSummaryRecord` 必须包含列表查询所需的所有字段：

```java
public record SessionSummaryRecord(
    String sessionId,
    String status,
    int roundCount,
    String finalTitle,
    String finalComment,
    String pendingEvent,
    String pendingOptionsJson,
    String currentAttributesJson,
    java.time.Instant updatedAt,
    String characterId,
    String characterName,
    String playerClass,
    String playerBio,
    String age,
    String gender,
    String personality,
    String origin,
    String talentsJson,
    String worldSnapshotJson,
    String worldType,
    String worldName,
    String worldTheme
) {}
```

`GameSessionRecord`、`CharacterRecord`、`WorldTemplateRecord`、`GameTurnRecord` 字段名必须与 SQL alias 一致。

- [ ] **Step 4：写响应映射测试**

测试 CUSTOM world 映射：

```java
@Test
void mapsCustomWorldSummaryToFrontendWorldType() {
  SessionResponseMapper mapper = new SessionResponseMapper(jsonCodec);
  SessionSummaryRecord record = new SessionSummaryRecord(
      "session-1", "ACTIVE", 3, null, null, null,
      "[]", "[{\"id\":\"strength\",\"value\":7}]",
      Instant.parse("2026-07-08T00:00:00Z"),
      "char-1", "阿岚", "游侠", "边境出生", null, "female", null, null,
      "[\"quick-shot\"]", "{\"title\":\"自定义世界\"}",
      "CUSTOM", "自定义世界", "custom"
  );

  PersistedSessionSummary summary = mapper.toSummary(record);

  assertThat(summary.worldType()).isEqualTo("custom_world");
  assertThat(summary.currentAttributes()).hasSize(1);
  assertThat(summary.talents()).containsExactly("quick-shot");
}
```

- [ ] **Step 5：实现 `SessionResponseMapper`**

映射规则：

- `worldType == "CUSTOM"` 时，前端 `worldType` 返回 `custom_world`。
- 非 CUSTOM 时，前端 `worldType` 返回 `worldTheme`。
- `status == "FINISHED"` 时，`isFinished=true`。
- JSON array 字段通过 `JsonCodec.arrayOrEmpty`。
- talents 通过 `JsonCodec.stringArrayOrEmpty`。
- `worldSnapshotJson` 和 `configJson` 通过 `JsonCodec.objectOrNull`。

- [ ] **Step 6：运行映射测试**

执行：

```bash
mvn -f apps/server-java/pom.xml -Dtest=SessionResponseMapperTest test
```

预期：全部通过。

- [ ] **Step 7：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/session/api apps/server-java/src/main/java/com/intavern/session/persistence/record apps/server-java/src/main/java/com/intavern/session/service/SessionResponseMapper.java apps/server-java/src/test/java/com/intavern/session/service/SessionResponseMapperTest.java
git commit -m "feat(java): add session dto and response mapping"
```

---

## Task 3：会话持久层 SQL

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/session/persistence/GameSessionMapper.java`
- 新增：`apps/server-java/src/main/resources/mapper/session/GameSessionMapper.xml`

**接口：**

- 消费：Phase 0.5 Java baseline schema。
- 产出：`GameSessionMapper` 供 `WorldTemplateService` 和 `GameSessionService` 使用。

- [ ] **Step 1：定义 mapper 接口**

`GameSessionMapper.java`：

```java
public interface GameSessionMapper {
  int countUserSessions(String userId);
  List<SessionSummaryRecord> selectUserSessions(String userId, int limit, int offset);
  WorldTemplateRecord selectWorldTemplateByNameAndType(String name, String type);
  int insertWorldTemplate(WorldTemplateRecord record);
  CharacterRecord selectCharacterById(String id);
  int insertCharacter(CharacterRecord record);
  int insertGameSession(GameSessionRecord record);
  GameSessionRecord selectSessionById(String sessionId);
  GameSessionRecord selectSessionByIdForUpdate(String sessionId);
  int countTurns(String sessionId);
  List<GameTurnRecord> selectTurns(String sessionId, int limit, int offset);
  Integer selectMaxTurnNo(String sessionId);
  int insertTurn(GameTurnRecord record);
  int updateSessionAfterTurn(String sessionId, int roundCount, String currentAttributesJson, String pendingOptionsJson, String pendingEvent, String status, java.time.Instant endedAt);
  int finalizeSession(String sessionId, String finalTitle, String finalComment, String currentAttributesJson, java.time.Instant endedAt);
  int deleteSession(String sessionId);
}
```

- [ ] **Step 2：实现列表 SQL**

`selectUserSessions` 必须使用：

```xml
<select id="selectUserSessions" resultType="com.intavern.session.persistence.record.SessionSummaryRecord">
  SELECT
    s."id" AS "sessionId",
    s."status"::text AS "status",
    s."roundCount",
    s."finalTitle",
    s."finalComment",
    s."pendingEvent",
    s."pendingOptionsJson"::text AS "pendingOptionsJson",
    s."currentAttributesJson"::text AS "currentAttributesJson",
    s."updatedAt",
    c."id" AS "characterId",
    c."name" AS "characterName",
    c."className" AS "playerClass",
    c."bio" AS "playerBio",
    c."age",
    c."gender",
    c."personality",
    c."origin",
    c."talentsJson"::text AS "talentsJson",
    c."worldSnapshotJson"::text AS "worldSnapshotJson",
    w."type"::text AS "worldType",
    w."name" AS "worldName",
    w."theme" AS "worldTheme"
  FROM "GameSession" s
  JOIN "Character" c ON c."id" = s."characterId"
  JOIN "WorldTemplate" w ON w."id" = s."worldTemplateId"
  WHERE s."userId" = #{userId}
  ORDER BY s."updatedAt" DESC
  LIMIT #{limit}
  OFFSET #{offset}
</select>
```

- [ ] **Step 3：实现详情 SQL**

`selectSessionById` 必须 join character 和 world template，alias 与 record 字段一致。`selectTurns` 必须按 `turnNo ASC`：

```xml
<select id="selectTurns" resultType="com.intavern.session.persistence.record.GameTurnRecord">
  SELECT
    "id",
    "sessionId",
    "turnNo",
    "userActionType"::text AS "userActionType",
    "userActionText",
    "storyText",
    "randomEventJson"::text AS "randomEventJson",
    "scoreChangesJson"::text AS "scoreChangesJson",
    "breakthroughFlagsJson"::text AS "breakthroughFlagsJson",
    "optionsJson"::text AS "optionsJson",
    "attributesBeforeJson"::text AS "attributesBeforeJson",
    "attributesAfterJson"::text AS "attributesAfterJson",
    "requestTraceId",
    "rawLlmResponseJson"::text AS "rawLlmResponseJson",
    "promptVersion",
    "createdAt"
  FROM "GameTurn"
  WHERE "sessionId" = #{sessionId}
  ORDER BY "turnNo" ASC
  LIMIT #{limit}
  OFFSET #{offset}
</select>
```

- [ ] **Step 4：实现写入 SQL**

世界模板插入：

```xml
<insert id="insertWorldTemplate">
  INSERT INTO "WorldTemplate" (
    "id", "type", "name", "theme", "sourceText", "configJson",
    "createdById", "status", "visibility", "versionNo",
    "moderationStatus", "createdAt", "updatedAt"
  ) VALUES (
    #{id},
    CAST(#{type} AS "WorldTemplateType"),
    #{name},
    #{theme},
    #{sourceText},
    CAST(#{configJson} AS jsonb),
    #{createdById},
    #{status},
    CAST(#{visibility} AS "WorldVisibility"),
    #{versionNo},
    CAST(#{moderationStatus} AS "ModerationStatus"),
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
  )
</insert>
```

会话更新必须设置 `updatedAt=CURRENT_TIMESTAMP`：

```xml
<update id="updateSessionAfterTurn">
  UPDATE "GameSession"
  SET
    "roundCount" = #{roundCount},
    "currentAttributesJson" = CAST(#{currentAttributesJson} AS jsonb),
    "pendingOptionsJson" = CAST(#{pendingOptionsJson} AS jsonb),
    "pendingEvent" = #{pendingEvent},
    "status" = CAST(#{status} AS "SessionStatus"),
    "endedAt" = #{endedAt},
    "updatedAt" = CURRENT_TIMESTAMP
  WHERE "id" = #{sessionId}
</update>
```

- [ ] **Step 5：运行资源扫描编译**

执行：

```bash
mvn -f apps/server-java/pom.xml -DskipTests compile
```

预期：mapper 接口和 XML 资源通过编译扫描。

- [ ] **Step 6：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/session/persistence apps/server-java/src/main/resources/mapper/session
git commit -m "feat(java): add session persistence mapper"
```

---

## Task 4：世界模板服务

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/session/domain/WorldTemplateDraft.java`
- 新增：`apps/server-java/src/main/java/com/intavern/session/service/WorldTemplateService.java`
- 新增：`apps/server-java/src/test/java/com/intavern/session/service/WorldTemplateServiceTest.java`

**接口：**

- 消费：`GameSessionMapper`、`EntityIdGenerator`、`JsonCodec`。
- 产出：`WorldTemplateService.ensureWorldTemplate(CreateSessionCommand command)`。

- [ ] **Step 1：写世界名称映射测试**

测试 preset：

```java
@Test
void createsPresetWorldTemplateWithOfficialVisibility() {
  WorldTemplateService service = new WorldTemplateService(mapper, idGenerator, jsonCodec);
  CreateSessionCommand command = commandWithWorldType("fantasy", null);

  WorldTemplateRecord record = service.ensureWorldTemplate(command);

  assertThat(record.type()).isEqualTo("PRESET");
  assertThat(record.name()).isEqualTo("古典奇幻");
  assertThat(record.theme()).isEqualTo("fantasy");
  assertThat(record.visibility()).isEqualTo("OFFICIAL");
  assertThat(record.moderationStatus()).isEqualTo("APPROVED");
}
```

测试 custom：

```java
@Test
void createsCustomWorldTemplateUsingCustomTitle() {
  CreateSessionCommand command = commandWithWorldType("custom_world", Map.of("title", "星尘边境", "theme", "space frontier"));

  WorldTemplateRecord record = service.ensureWorldTemplate(command);

  assertThat(record.type()).isEqualTo("CUSTOM");
  assertThat(record.name()).isEqualTo("星尘边境");
  assertThat(record.theme()).isEqualTo("space frontier");
  assertThat(record.visibility()).isEqualTo("PRIVATE");
  assertThat(record.createdById()).isEqualTo(command.userId());
}
```

- [ ] **Step 2：实现 `WorldTemplateService`**

世界名称映射必须包含：

```java
private static final Map<String, String> WORLD_LABELS = Map.ofEntries(
    Map.entry("fantasy", "古典奇幻"),
    Map.entry("cyberpunk", "赛博朋克"),
    Map.entry("wasteland", "废土末日"),
    Map.entry("scifi", "科幻太空"),
    Map.entry("post_apocalyptic", "后启示录"),
    Map.entry("urban_fantasy", "都市奇幻"),
    Map.entry("steampunk", "蒸汽朋克"),
    Map.entry("horror", "恐怖惊悚"),
    Map.entry("western", "西部荒原"),
    Map.entry("noir", "黑色侦探"),
    Map.entry("custom_world", "自定义世界")
);
```

复用规则：

- `worldType == "custom_world"` 时，查找 `name + type=CUSTOM`。
- 非 custom 时，查找 `name + type=PRESET`。
- 找到已有模板则直接返回。
- 找不到时创建新模板。

- [ ] **Step 3：运行世界模板测试**

执行：

```bash
mvn -f apps/server-java/pom.xml -Dtest=WorldTemplateServiceTest test
```

预期：全部通过。

- [ ] **Step 4：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/session/domain/WorldTemplateDraft.java apps/server-java/src/main/java/com/intavern/session/service/WorldTemplateService.java apps/server-java/src/test/java/com/intavern/session/service/WorldTemplateServiceTest.java
git commit -m "feat(java): add world template selection"
```

---

## Task 5：会话业务服务

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/session/domain/CreateSessionCommand.java`
- 新增：`apps/server-java/src/main/java/com/intavern/session/domain/CreateTurnCommand.java`
- 新增：`apps/server-java/src/main/java/com/intavern/session/domain/FinalizeSessionCommand.java`
- 新增：`apps/server-java/src/main/java/com/intavern/session/service/GameSessionService.java`
- 新增：`apps/server-java/src/test/java/com/intavern/session/service/GameSessionServiceTest.java`

**接口：**

- 消费：`GameSessionMapper`、`WorldTemplateService`、`SessionResponseMapper`、`JsonCodec`、`EntityIdGenerator`。
- 产出：Controller 可调用的会话读写服务。

- [ ] **Step 1：定义服务 public 方法**

`GameSessionService` 必须提供：

```java
UserSessionListResponse listUserSessions(String userId, Integer page, Integer limit);
void assertSessionOwnership(String sessionId, String userId);
PersistedSessionDetail getSession(String sessionId, Integer turnPage, Integer turnLimit);
PersistedSessionDetail createSession(CreateSessionCommand command);
PersistedSessionDetail appendTurn(String sessionId, CreateTurnCommand command);
PersistedSessionDetail finalizeSession(String sessionId, FinalizeSessionCommand command);
DeleteSessionResponse deleteSession(String sessionId);
```

- [ ] **Step 2：写所有权测试**

```java
@Test
void rejectsSessionOwnedByAnotherUser() {
  given(mapper.selectSessionById("session-1")).willReturn(sessionOwnedBy("user-b"));

  assertThatThrownBy(() -> service.assertSessionOwnership("session-1", "user-a"))
      .isInstanceOf(BusinessException.class)
      .extracting("errorCode")
      .isEqualTo(ErrorCode.SESSION_FORBIDDEN);
}
```

- [ ] **Step 3：实现分页规则**

`listUserSessions`：

- `page = max(1, page == null ? 1 : page)`。
- `limit = min(100, max(1, limit == null ? 20 : limit))`。
- `offset = (page - 1) * limit`。
- `total = mapper.countUserSessions(userId)`。
- `items = mapper.selectUserSessions(userId, limit, offset).stream().map(responseMapper::toSummary).toList()`。

- [ ] **Step 4：实现创建会话**

`createSession` 规则：

- `command.userId()` 必须来自当前登录用户。
- `setup.playerName`、`setup.playerClass`、`setup.worldType` 为空时抛 `SESSION_INVALID_REQUEST`。
- 使用 `WorldTemplateService.ensureWorldTemplate(command)` 获取世界模板。
- 插入 `"Character"`。
- 插入 `"GameSession"`，`status=ACTIVE`、`roundCount=0`。
- 如果 `storyText` 非空，插入第一条 `"GameTurn"`：`turnNo=1`、`userActionType=OPENING`、`storyText=<storyText>`、`optionsJson=<pendingOptions or []>`、`attributesAfterJson=<attributes or []>`、`randomEventJson={"triggered":false,"event_desc":<pendingEvent or "">}`。
- 整个方法使用 `@Transactional`。
- 返回 `getSession(createdSessionId, null, null)`。

- [ ] **Step 5：实现追加回合**

`appendTurn` 规则：

- `storyText` 为空时抛 `SESSION_INVALID_REQUEST`。
- 使用 `selectSessionByIdForUpdate(sessionId)` 锁定会话行。
- 会话不存在时抛 `SESSION_NOT_FOUND`。
- `nextTurnNo = mapper.selectMaxTurnNo(sessionId) + 1`，空值按 0 处理。
- `nextRoundCount = 当前 roundCount + 1`，仅当 `userActionType` 是 `OPTION` 或 `FREE_TEXT`。
- 插入 `"GameTurn"`。
- 更新 `"GameSession"`：
  - `currentAttributesJson = attributesAfter || attributesBefore || []`
  - `pendingOptionsJson = options || []`
  - `pendingEvent = pendingEvent`
  - `status = FINISHED` 且 `endedAt=now` 当 `userActionType=ENDING`
  - 否则 `status = ACTIVE` 且 `endedAt=null`
- 捕获唯一索引冲突时抛 `SESSION_TURN_CONFLICT`。
- 返回 `getSession(sessionId, null, null)`。

- [ ] **Step 6：实现结束和删除**

`finalizeSession`：

- 会话不存在抛 `SESSION_NOT_FOUND`。
- 更新 `status=FINISHED`、`finalTitle`、`finalComment`、`currentAttributesJson=currentAttributes or []`、`endedAt=now`。
- 返回详情。

`deleteSession`：

- 会话不存在抛 `SESSION_NOT_FOUND`。
- 删除 `"GameSession"`，依赖 `"GameTurn"` 的 `ON DELETE CASCADE`。
- 返回 `{ ok: true, sessionId }`。

- [ ] **Step 7：运行服务测试**

执行：

```bash
mvn -f apps/server-java/pom.xml -Dtest=GameSessionServiceTest test
```

预期：全部通过。

- [ ] **Step 8：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/session/domain apps/server-java/src/main/java/com/intavern/session/service/GameSessionService.java apps/server-java/src/test/java/com/intavern/session/service/GameSessionServiceTest.java
git commit -m "feat(java): add game session service"
```

---

## Task 6：会话 Controller 和用户存档列表切换

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/session/api/GameSessionController.java`
- 新增：`apps/server-java/src/test/java/com/intavern/session/api/GameSessionControllerTest.java`
- 修改：`apps/server-java/src/main/java/com/intavern/user/api/UserController.java`
- 修改：`apps/server-java/src/main/java/com/intavern/user/service/UserService.java`
- 新增：`apps/server-java/src/test/java/com/intavern/user/api/UserSavesControllerTest.java`

**接口：**

- 消费：`GameSessionService`、`RequestUserContext`。
- 产出：Java 版本 session API 和真实 `/api/users/:userId/saves`。

- [ ] **Step 1：实现 `GameSessionController`**

路由必须保持：

```java
@RestController
@RequestMapping("/api/sessions")
public class GameSessionController {
  @GetMapping("/user/{userId}")
  public ApiResponse<UserSessionListResponse> listSessions(@PathVariable String userId, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer limit) {}

  @GetMapping("/{sessionId}")
  public ApiResponse<PersistedSessionDetail> getSession(@PathVariable String sessionId, @RequestParam(required = false) Integer turnPage, @RequestParam(required = false) Integer turnLimit) {}

  @PostMapping
  public ApiResponse<PersistedSessionDetail> createSession(@Valid @RequestBody CreateSessionRequest request) {}

  @PostMapping("/{sessionId}/turns")
  public ApiResponse<PersistedSessionDetail> appendTurn(@PathVariable String sessionId, @Valid @RequestBody CreateTurnRequest request) {}

  @PostMapping("/{sessionId}/finalize")
  public ApiResponse<PersistedSessionDetail> finalizeSession(@PathVariable String sessionId, @Valid @RequestBody FinalizeSessionRequest request) {}

  @DeleteMapping("/{sessionId}")
  public ApiResponse<DeleteSessionResponse> deleteSession(@PathVariable String sessionId) {}
}
```

所有读取和写入都必须先校验所有权：

- `listSessions`：path `userId` 必须等于 `RequestUserContext.require().userId()`，否则抛 `SESSION_FORBIDDEN`。
- `getSession`、`appendTurn`、`finalizeSession`、`deleteSession`：先调用 `gameSessionService.assertSessionOwnership(sessionId, currentUser.userId())`。
- `createSession`：忽略 request.userId，使用 current user id 创建 `CreateSessionCommand`。

- [ ] **Step 2：写 Controller 所有权测试**

```java
@Test
void createSessionIgnoresBodyUserIdAndUsesAuthenticatedUser() throws Exception {
  RequestUserContext.set(new CurrentUser("auth-user", "a@example.com", "USER", List.of()));

  mvc.perform(post("/api/sessions")
      .contentType(MediaType.APPLICATION_JSON)
      .content("{\"userId\":\"forged-user\",\"setup\":{\"playerName\":\"阿岚\",\"playerClass\":\"游侠\",\"worldType\":\"fantasy\"},\"attributes\":[],\"talents\":[]}"))
    .andExpect(status().isOk());

  verify(gameSessionService).createSession(argThat(command -> command.userId().equals("auth-user")));
}
```

- [ ] **Step 3：替换 `/api/users/:userId/saves` 过渡逻辑**

`UserController.listSaves` 改为：

```java
@GetMapping("/{userId}/saves")
public ApiResponse<UserSessionListResponse> listSaves(
    @PathVariable String userId,
    @RequestParam(required = false) Integer page,
    @RequestParam(required = false) Integer limit
) {
  CurrentUser currentUser = RequestUserContext.require();
  if (!currentUser.userId().equals(userId)) {
    throw new BusinessException(ErrorCode.USER_FORBIDDEN);
  }
  return ApiResponse.ok(gameSessionService.listUserSessions(userId, page, limit));
}
```

- [ ] **Step 4：运行 Controller 测试**

执行：

```bash
mvn -f apps/server-java/pom.xml -Dtest=GameSessionControllerTest,UserSavesControllerTest test
```

预期：全部通过。

- [ ] **Step 5：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/session/api/GameSessionController.java apps/server-java/src/main/java/com/intavern/user apps/server-java/src/test/java/com/intavern/session/api apps/server-java/src/test/java/com/intavern/user/api/UserSavesControllerTest.java
git commit -m "feat(java): expose session persistence endpoints"
```

---

## Task 7：前端存档链路回归测试

**文件：**

- 新增：`src/services/__tests__/sessionPersistence.java-backend.test.ts`

**接口：**

- 消费：Phase 1 的 `apiClient.unwrapApiResponse`。
- 产出：前端 session persistence 在 Java envelope 下仍返回原始 data。

- [ ] **Step 1：写创建存档解包测试**

测试：

```ts
it('creates persisted session from Java envelope', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(JSON.stringify({
    code: 'SUCCESS',
    message: 'OK',
    data: {
      sessionId: 'session-1',
      status: 'ACTIVE',
      roundCount: 0,
      currentAttributes: [],
      pendingOptions: [],
      startedAt: '2026-07-08T00:00:00Z',
      updatedAt: '2026-07-08T00:00:00Z',
      turnTotal: 0,
      character: { id: 'char-1', name: '阿岚', className: '游侠', attributes: [], talents: [] },
      world: { id: 'world-1', type: 'PRESET', name: '古典奇幻', theme: 'fantasy' },
      turns: []
    },
    traceId: 'trace-session',
    timestamp: '2026-07-08T00:00:00Z'
  }), { status: 200, headers: { 'Content-Type': 'application/json' } })));

  const detail = await createPersistedSession({
    userId: 'auth-user',
    setup: { playerName: '阿岚', playerClass: '游侠', worldType: 'fantasy', backstory: '' } as never,
    attributes: [],
    talents: []
  });

  expect(detail?.sessionId).toBe('session-1');
});
```

- [ ] **Step 2：运行前端测试**

执行：

```bash
npm test -- --run src/services/__tests__/sessionPersistence.java-backend.test.ts
npm run typecheck
```

预期：测试通过，TypeScript 无错误。

- [ ] **Step 3：提交**

```bash
git add src/services/__tests__/sessionPersistence.java-backend.test.ts
git commit -m "test(frontend): cover Java session persistence envelope"
```

---

## Task 8：Phase 2 集成验收

**文件：**

- 修改：无新增业务文件。

**接口：**

- 消费：Task 1-7 全部产物。
- 产出：Java 后台可完成存档 CRUD 主要链路。

- [ ] **Step 1：运行 Java 和前端测试**

执行：

```bash
mvn -f apps/server-java/pom.xml test
npm test -- --run src/services/__tests__/sessionPersistence.java-backend.test.ts
npm run typecheck
```

预期：全部通过。

- [ ] **Step 2：启动依赖并启动 Java 后台**

执行：

```bash
docker compose -f infra/docker-compose.yml up -d postgres redis minio create-bucket
bash scripts/db-migrate-java.sh config/local-stack.env
SPRING_PROFILES_ACTIVE=local mvn -f apps/server-java/pom.xml spring-boot:run
```

预期：`GET /api/health` 返回 `SUCCESS`。

- [ ] **Step 3：登录并创建会话**

执行登录后取 `ACCESS_TOKEN`，再执行：

```bash
curl -sS http://127.0.0.1:3000/api/sessions \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"userId":"forged-user","setup":{"playerName":"阿岚","playerClass":"游侠","worldType":"fantasy","playerBio":"边境出生"},"attributes":[{"id":"strength","value":7}],"talents":["quick-shot"],"storyText":"旅程开始。","pendingOptions":[{"text":"向森林前进"}],"modelProvider":"ollama","modelName":"deepseek-r1"}'
```

预期：

- `code=SUCCESS`。
- `data.sessionId` 存在。
- `data.character.name=阿岚`。
- 真实写入的 `GameSession.userId` 是当前登录用户，不是 `forged-user`。

- [ ] **Step 4：追加回合**

执行：

```bash
curl -sS http://127.0.0.1:3000/api/sessions/$SESSION_ID/turns \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"userActionType":"OPTION","userActionText":"向森林前进","storyText":"你踏入森林。","options":[{"text":"继续探索"}],"attributesBefore":[{"id":"strength","value":7}],"attributesAfter":[{"id":"strength","value":8}]}'
```

预期：`data.roundCount=1`，`data.turns` 至少包含 2 条。

- [ ] **Step 5：查询列表和详情**

执行：

```bash
curl -sS http://127.0.0.1:3000/api/users/$USER_ID/saves \
  -H "Authorization: Bearer $ACCESS_TOKEN"

curl -sS http://127.0.0.1:3000/api/sessions/$SESSION_ID \
  -H "Authorization: Bearer $ACCESS_TOKEN"
```

预期：

- 列表 `data.items[0].sessionId=$SESSION_ID`。
- 详情 `data.sessionId=$SESSION_ID`。
- 详情 `data.turnTotal` 等于真实回合数。

- [ ] **Step 6：结束和删除**

执行：

```bash
curl -sS http://127.0.0.1:3000/api/sessions/$SESSION_ID/finalize \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"finalTitle":"林间归人","finalComment":"旅程暂告一段落。","currentAttributes":[{"id":"strength","value":8}]}'

curl -sS http://127.0.0.1:3000/api/sessions/$SESSION_ID \
  -X DELETE \
  -H "Authorization: Bearer $ACCESS_TOKEN"
```

预期：结束返回 `status=FINISHED`，删除返回 `data.ok=true`。

- [ ] **Step 7：提交验收记录**

如果只需要记录验证：

```bash
git status --short
git commit --allow-empty -m "test(java): verify session persistence phase"
```

---

## 自查结果

- 设计覆盖：本计划覆盖前端当前使用的持久化存档链路：创建、追加、结束、读取列表、读取详情、删除。
- 暂缓内容：LLM 同步生成、SSE 流式生成、quota 扣减、LLM request log 和审计日志不在本计划内，放入 Phase 3/Phase 4。
- 安全修复：创建会话时不再信任 body `userId`，改用认证上下文里的当前用户。
- 迁移修复：Phase 1 的 `/api/users/:userId/saves` 过渡空列表改为真实查询。
- 数据库一致性：所有 JSONB 写入显式 cast，所有 enum 写入显式 cast，所有 PascalCase/camelCase 标识符显式双引号。
- 前端一致性：不改变 `src/services/sessionPersistence.ts` 的 URL 契约，继续依赖 Phase 1 的 envelope 解包。

---

## 执行交接

Plan complete and saved to `docs/superpowers/plans/2026-07-08-java-backend-phase2-session-persistence.md`. Two execution options:

**1. Subagent-Driven（推荐）** - 每个 task 派发一个新 subagent，我在 task 之间 review，适合会话持久化这种 SQL 和契约都较多的迁移。

**2. Inline Execution** - 在当前会话里使用 `superpowers:executing-plans` 执行，按 task 批量推进并设置检查点。

建议执行顺序：Phase 0 → Phase 1 → Phase 2。

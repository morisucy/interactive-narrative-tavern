# Java 后台 Phase 3 LLM 生成与配额迁移实施计划

> **给 agentic worker 的要求：** 实施本计划时必须使用 `superpowers:subagent-driven-development`（推荐）或 `superpowers:executing-plans`。所有步骤使用 checkbox（`- [ ]`）追踪。

**目标：** 在 Phase 2 会话持久化之上迁移同步生成、SSE 流式生成、LLM 调用日志、每日配额、接口限流、并发保护和熔断保护。

**架构：** Java 后台继续使用 Phase 2 的 `GameSessionService` 作为会话状态写入入口，Phase 3 增加 `LlmClient`、`LlmResponseParser`、`QuotaService`、`GenerationRateLimitService` 和 `LlmRequestLogMapper`。同步接口返回 Java `ApiResponse<T>` envelope，流式接口保持前端 `streamClient.ts` 当前消费的 SSE event 格式：`{ type: "chunk" | "done" | "error", data: ... }`。

**技术栈：** Java 21、Spring Boot 3、Maven、Spring WebClient、SseEmitter、MyBatis Plus、PostgreSQL JSONB、Redis、Jackson、OpenAI-compatible Chat Completions。

## 全局约束

- 本计划必须在 Phase 0、Phase 1、Phase 2 已完成后执行。
- 不删除 `apps/api`；NestJS 继续作为行为参考。
- 本计划只迁移 `/api/sessions/:sessionId/generate-turn` 和 `/api/sessions/:sessionId/generate-turn-stream`。
- 同步生成请求超时保持 120 秒。
- 流式生成请求超时保持 120 秒。
- 单用户生成接口限流保持 10 次/分钟。
- 默认每日 turn 限额为 50。
- 默认每日 token 限额为 100000。
- quota plan Redis TTL 保持 1 小时。
- usage Redis TTL 保持 5 分钟。
- LLM 最大并发默认值为 5。
- LLM 熔断阈值保持连续失败 5 次。
- LLM 熔断冷却时间保持 30 秒。
- 流式生成内容少于 50 字符时不落库，并向前端发送 error event。
- `score_changes` 每个属性变动必须 clamp 到 `[-3, 3]`。
- 普通属性值必须 clamp 到 `[0, 10]`。
- breakthrough 属性值允许上限 15。
- LLM 调用日志必须写入 `"LlmRequestLog"`；日志写入失败不能影响主流程返回。
- 如果 `.kiro/` 作为无关未跟踪目录存在，不要触碰它。

---

## 依赖输入

Phase 2 必须已经提供：

- `GameSessionController`
- `GameSessionService`
- `GameSessionMapper`
- `PersistedSessionTurn`
- `JsonCodec`
- `RequestUserContext`
- `EntityIdGenerator`

本计划会扩展 `GameSessionService`，新增生成上下文准备和生成回合落库方法。

## 文件结构

新增 Java 文件：

- `apps/server-java/src/main/java/com/intavern/llm/config/LlmProperties.java`：LLM 类型化配置。
- `apps/server-java/src/main/java/com/intavern/llm/domain/ChatMessage.java`：LLM message。
- `apps/server-java/src/main/java/com/intavern/llm/domain/ChatCompletionRequest.java`：非流式调用输入。
- `apps/server-java/src/main/java/com/intavern/llm/domain/ChatCompletionResult.java`：非流式调用输出。
- `apps/server-java/src/main/java/com/intavern/llm/domain/LlmStreamEvent.java`：LLM 流式事件。
- `apps/server-java/src/main/java/com/intavern/llm/domain/ParsedLlmResponse.java`：结构化 LLM 响应。
- `apps/server-java/src/main/java/com/intavern/llm/service/LlmConcurrencyLimiter.java`：进程内并发保护。
- `apps/server-java/src/main/java/com/intavern/llm/service/LlmCircuitBreaker.java`：进程内熔断保护。
- `apps/server-java/src/main/java/com/intavern/llm/service/LlmResponseParser.java`：LLM JSON 解析和降级填充。
- `apps/server-java/src/main/java/com/intavern/llm/service/LlmClient.java`：OpenAI-compatible Chat Completions 客户端。
- `apps/server-java/src/main/java/com/intavern/llm/persistence/LlmRequestLogMapper.java`：LLM 请求日志 mapper。
- `apps/server-java/src/main/java/com/intavern/llm/persistence/record/LlmRequestLogRecord.java`：LLM 请求日志记录。
- `apps/server-java/src/main/resources/mapper/llm/LlmRequestLogMapper.xml`：显式 SQL。
- `apps/server-java/src/main/java/com/intavern/quota/domain/QuotaCheckResult.java`：配额检查结果。
- `apps/server-java/src/main/java/com/intavern/quota/domain/QuotaPlanSnapshot.java`：配额计划快照。
- `apps/server-java/src/main/java/com/intavern/quota/domain/UsageSnapshot.java`：每日用量快照。
- `apps/server-java/src/main/java/com/intavern/quota/persistence/QuotaMapper.java`：配额 mapper。
- `apps/server-java/src/main/java/com/intavern/quota/persistence/record/UserQuotaRecord.java`：用户 quota 记录。
- `apps/server-java/src/main/java/com/intavern/quota/persistence/record/UserUsageDailyRecord.java`：用户每日用量记录。
- `apps/server-java/src/main/resources/mapper/quota/QuotaMapper.xml`：显式 SQL。
- `apps/server-java/src/main/java/com/intavern/quota/service/QuotaService.java`：每日配额检查和扣减。
- `apps/server-java/src/main/java/com/intavern/quota/service/GenerationRateLimitService.java`：10/min 生成限流。
- `apps/server-java/src/main/java/com/intavern/session/api/dto/GenerateTurnRequest.java`：生成请求。
- `apps/server-java/src/main/java/com/intavern/session/domain/GenerationContext.java`：LLM prompt 上下文。
- `apps/server-java/src/main/java/com/intavern/session/domain/FinalizeGeneratedTurnCommand.java`：生成结果落库命令。

修改 Java 文件：

- `apps/server-java/pom.xml`：增加 `spring-boot-starter-webflux`。
- `apps/server-java/src/main/resources/application.yml`：增加 LLM、quota、rate-limit 配置。
- `apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java`：增加 LLM、quota、限流错误码。
- `apps/server-java/src/main/java/com/intavern/session/api/GameSessionController.java`：新增同步生成和流式生成接口。
- `apps/server-java/src/main/java/com/intavern/session/service/GameSessionService.java`：增加 prompt 构建、生成回合落库、属性 clamp。
- `config/local-stack.env.example`：增加 Java/NestJS 共用 LLM 配置键。
- `scripts/render-stack-config.sh`：渲染 Java 服务 LLM 配置。

新增测试：

- `apps/server-java/src/test/java/com/intavern/llm/service/LlmResponseParserTest.java`
- `apps/server-java/src/test/java/com/intavern/llm/service/LlmConcurrencyLimiterTest.java`
- `apps/server-java/src/test/java/com/intavern/llm/service/LlmCircuitBreakerTest.java`
- `apps/server-java/src/test/java/com/intavern/quota/service/QuotaServiceTest.java`
- `apps/server-java/src/test/java/com/intavern/quota/service/GenerationRateLimitServiceTest.java`
- `apps/server-java/src/test/java/com/intavern/session/service/GenerationContextTest.java`
- `apps/server-java/src/test/java/com/intavern/session/service/FinalizeGeneratedTurnTest.java`
- `apps/server-java/src/test/java/com/intavern/session/api/GenerateTurnControllerTest.java`

前端修改：

- `src/services/streamClient.ts`：错误响应解析支持 Java envelope 中的 `message` 和 `code`。
- 新增 `src/services/__tests__/streamClient.java-error.test.ts`。

---

## Task 1：依赖、配置和错误码

**文件：**

- 修改：`apps/server-java/pom.xml`
- 修改：`apps/server-java/src/main/resources/application.yml`
- 修改：`apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java`
- 新增：`apps/server-java/src/main/java/com/intavern/llm/config/LlmProperties.java`
- 修改：`config/local-stack.env.example`
- 修改：`scripts/render-stack-config.sh`

**接口：**

- 消费：Phase 0 的配置渲染和 `ErrorCode`。
- 产出：LLM、quota、rate-limit 配置和错误码。

- [ ] **Step 1：增加 WebClient 依赖**

在 `apps/server-java/pom.xml` 增加：

```xml
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-webflux</artifactId>
</dependency>
```

- [ ] **Step 2：增加应用配置**

在 `application.yml` 合并：

```yaml
intavern:
  llm:
    base-url: ${LLM_BASE_URL:http://127.0.0.1:1234/v1}
    model: ${LLM_MODEL:deepseek-r1}
    api-key: ${LLM_API_KEY:lm-studio}
    max-concurrency: ${LLM_MAX_CONCURRENCY:5}
    request-timeout-ms: ${LLM_REQUEST_TIMEOUT_MS:120000}
    circuit-failure-threshold: ${LLM_CIRCUIT_FAILURE_THRESHOLD:5}
    circuit-cooldown-ms: ${LLM_CIRCUIT_COOLDOWN_MS:30000}
    stream-min-content-length: ${LLM_STREAM_MIN_CONTENT_LENGTH:50}
  quota:
    default-daily-turn-limit: ${QUOTA_DEFAULT_DAILY_TURN_LIMIT:50}
    default-daily-token-limit: ${QUOTA_DEFAULT_DAILY_TOKEN_LIMIT:100000}
    plan-cache-ttl-seconds: ${QUOTA_PLAN_CACHE_TTL_SECONDS:3600}
    usage-cache-ttl-seconds: ${QUOTA_USAGE_CACHE_TTL_SECONDS:300}
  rate-limit:
    generate-limit-per-minute: ${GENERATE_LIMIT_PER_MINUTE:10}
```

- [ ] **Step 3：增加错误码**

在 `ErrorCode.java` 增加：

```java
LLM_UNAVAILABLE(503, "LLM_UNAVAILABLE", "LLM 服务暂时不可用"),
LLM_CAPACITY_EXCEEDED(503, "LLM_CAPACITY_EXCEEDED", "LLM 服务并发已满"),
LLM_PARSE_FAILED(502, "LLM_PARSE_FAILED", "LLM 响应解析失败"),
LLM_EMPTY_RESPONSE(502, "LLM_EMPTY_RESPONSE", "LLM 返回内容为空"),
QUOTA_EXCEEDED(429, "QUOTA_EXCEEDED", "今日配额已用尽，请明天再试或升级配额计划"),
GENERATION_RATE_LIMITED(429, "GENERATION_RATE_LIMITED", "生成请求过于频繁，请稍后再试");
```

- [ ] **Step 4：定义 `LlmProperties`**

```java
@ConfigurationProperties(prefix = "intavern.llm")
public record LlmProperties(
    String baseUrl,
    String model,
    String apiKey,
    int maxConcurrency,
    long requestTimeoutMs,
    int circuitFailureThreshold,
    long circuitCooldownMs,
    int streamMinContentLength
) {}
```

确保启动类或配置类启用：

```java
@EnableConfigurationProperties(LlmProperties.class)
```

- [ ] **Step 5：同步本地配置文件**

`config/local-stack.env.example` 增加：

```dotenv
LLM_BASE_URL=http://127.0.0.1:1234/v1
LLM_MODEL=deepseek-r1
LLM_API_KEY=lm-studio
LLM_MAX_CONCURRENCY=5
LLM_REQUEST_TIMEOUT_MS=120000
```

`scripts/render-stack-config.sh` 渲染 Java `.env` 时必须写入这五个变量。

- [ ] **Step 6：运行配置编译**

执行：

```bash
mvn -f apps/server-java/pom.xml -DskipTests compile
```

预期：编译通过。

- [ ] **Step 7：提交**

```bash
git add apps/server-java/pom.xml apps/server-java/src/main/resources/application.yml apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java apps/server-java/src/main/java/com/intavern/llm/config/LlmProperties.java config/local-stack.env.example scripts/render-stack-config.sh
git commit -m "feat(java): add llm generation config"
```

---

## Task 2：LLM 解析、并发和熔断基础能力

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/llm/domain/*.java`
- 新增：`apps/server-java/src/main/java/com/intavern/llm/service/LlmResponseParser.java`
- 新增：`apps/server-java/src/main/java/com/intavern/llm/service/LlmConcurrencyLimiter.java`
- 新增：`apps/server-java/src/main/java/com/intavern/llm/service/LlmCircuitBreaker.java`
- 新增测试：`apps/server-java/src/test/java/com/intavern/llm/service/*.java`

**接口：**

- 消费：`LlmProperties`。
- 产出：`LlmResponseParser.parse`、`LlmConcurrencyLimiter.acquire/release`、`LlmCircuitBreaker.isOpen/recordFailure/recordSuccess`。

- [ ] **Step 1：写 LLM 解析测试**

必须覆盖直接 JSON、markdown JSON、think 标签剥离、字段降级：

```java
@Test
void parsesJsonWrappedInMarkdownAndThinkTags() {
  String text = "<think>hidden</think>\n```json\n{\"story_text\":\"你醒来。\",\"next_options\":[\"起身\"],\"score_changes\":{\"strength\":5}}\n```";

  ParsedLlmResponse parsed = parser.parse(text);

  assertThat(parsed.storyText()).isEqualTo("你醒来。");
  assertThat(parsed.nextOptions()).hasSize(1);
  assertThat(parsed.scoreChanges()).containsEntry("strength", 5);
  assertThat(parsed.randomEvent().get("triggered")).isEqualTo(false);
}
```

- [ ] **Step 2：实现解析器**

解析顺序必须保持：

1. trim。
2. 删除 `<think>...</think>` 和 `<thinking>...</thinking>`。
3. 直接 `ObjectMapper.readValue`。
4. 提取 markdown 代码块。
5. 提取第一个 `{` 到最后一个 `}`。
6. 字段降级：
   - `story_text || narrative || text || "（叙事生成异常，请重试）"`
   - `next_options || options || [{ text: "继续探索", impact: {} }]`
   - `score_changes || attribute_changes || {}`
   - `random_event || event || { triggered: false, event_desc: "" }`
   - `breakthrough_flags || breakthroughs || {}`
7. `next_options` 最多返回 3 个。

- [ ] **Step 3：写并发和熔断测试**

并发测试：

```java
@Test
void rejectsAcquireWhenCapacityReached() {
  LlmConcurrencyLimiter limiter = new LlmConcurrencyLimiter(2);

  assertThat(limiter.acquire()).isTrue();
  assertThat(limiter.acquire()).isTrue();
  assertThat(limiter.acquire()).isFalse();
  limiter.release();
  assertThat(limiter.acquire()).isTrue();
}
```

熔断测试：

```java
@Test
void opensAfterFiveFailuresAndResetsAfterCooldown() {
  MutableClock clock = MutableClock.at(Instant.parse("2026-07-08T00:00:00Z"));
  LlmCircuitBreaker breaker = new LlmCircuitBreaker(5, Duration.ofSeconds(30), clock);

  IntStream.range(0, 5).forEach(i -> breaker.recordFailure());
  assertThat(breaker.isOpen()).isTrue();

  clock.advance(Duration.ofSeconds(31));
  assertThat(breaker.isOpen()).isFalse();
}
```

- [ ] **Step 4：实现并发和熔断**

`LlmConcurrencyLimiter` 使用 `AtomicInteger`，`acquire()` 满载返回 `false`，`release()` 不允许计数低于 0。

`LlmCircuitBreaker` 使用：

- `failureThreshold=5`
- `cooldown=30 seconds`
- `failureCount`
- `lastFailureTime`

冷却结束后第一次 `isOpen()` 返回 false，并将 `failureCount` 重置为 0。

- [ ] **Step 5：运行测试**

执行：

```bash
mvn -f apps/server-java/pom.xml -Dtest=LlmResponseParserTest,LlmConcurrencyLimiterTest,LlmCircuitBreakerTest test
```

预期：全部通过。

- [ ] **Step 6：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/llm/domain apps/server-java/src/main/java/com/intavern/llm/service apps/server-java/src/test/java/com/intavern/llm/service
git commit -m "feat(java): add llm parser and guards"
```

---

## Task 3：LLM 客户端和请求日志

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/llm/service/LlmClient.java`
- 新增：`apps/server-java/src/main/java/com/intavern/llm/persistence/LlmRequestLogMapper.java`
- 新增：`apps/server-java/src/main/java/com/intavern/llm/persistence/record/LlmRequestLogRecord.java`
- 新增：`apps/server-java/src/main/resources/mapper/llm/LlmRequestLogMapper.xml`

**接口：**

- 消费：`LlmProperties`、`LlmConcurrencyLimiter`、`LlmCircuitBreaker`、`JsonCodec`。
- 产出：`chatCompletion` 和 `streamChatCompletion`。

- [ ] **Step 1：定义客户端方法**

`LlmClient` public 方法：

```java
ChatCompletionResult chatCompletion(ChatCompletionRequest request);
Flux<LlmStreamEvent> streamChatCompletion(ChatCompletionRequest request);
```

`ChatCompletionRequest` 必须包含：

```java
List<ChatMessage> messages,
double temperature,
int maxTokens,
String sessionId,
String turnId,
String model,
boolean thinkEnabled
```

- [ ] **Step 2：实现请求 body**

非流式 body：

```json
{
  "model": "<model>",
  "messages": [],
  "stream": false,
  "temperature": 1.2,
  "max_tokens": 2048
}
```

流式 body 只把 `stream` 改为 `true`。

`thinkEnabled=true` 时增加：

```json
{ "thinking": { "type": "enabled", "budget_tokens": 4096 } }
```

- [ ] **Step 3：实现响应解析**

非流式响应内容来源优先级：

1. `message.content`
2. `message.reasoning_content`
3. `choices[0].message.content`
4. `choices[0].message.reasoning_content`

token usage：

- `usage.prompt_tokens || 0`
- `usage.completion_tokens || 0`

流式响应逐行解析 `data: ...`：

- `[DONE]` 跳过。
- `choices[0].delta.content` 或 `choices[0].delta.reasoning_content` 作为 chunk。
- 有 `usage` 时更新 prompt/completion token。

- [ ] **Step 4：实现请求日志 SQL**

`LlmRequestLogMapper.xml`：

```xml
<insert id="insert">
  INSERT INTO "LlmRequestLog" (
    "id", "sessionId", "turnId", "provider", "modelName",
    "requestPayloadJson", "responsePayloadJson",
    "promptTokens", "completionTokens", "latencyMs",
    "status", "errorMessage", "createdAt"
  ) VALUES (
    #{id}, #{sessionId}, #{turnId}, #{provider}, #{modelName},
    CAST(#{requestPayloadJson} AS jsonb),
    CAST(#{responsePayloadJson} AS jsonb),
    #{promptTokens}, #{completionTokens}, #{latencyMs},
    CAST(#{status} AS "LlmRequestStatus"),
    #{errorMessage},
    CURRENT_TIMESTAMP
  )
</insert>
```

日志 status 必须使用：`SUCCESS`、`FAILED`、`TIMEOUT`、`PARSE_ERROR`、`RATE_LIMITED`。

- [ ] **Step 5：实现失败语义**

- 熔断打开：抛 `BusinessException(LLM_UNAVAILABLE)`。
- 并发满：抛 `BusinessException(LLM_CAPACITY_EXCEEDED)`。
- HTTP 非 2xx：记录 `FAILED`，抛 `LLM_UNAVAILABLE`。
- 超时：记录 `TIMEOUT`，抛 `LLM_UNAVAILABLE`。
- 空 content：记录 `PARSE_ERROR`，抛 `LLM_EMPTY_RESPONSE`。
- 日志写入失败只记录应用日志，不改变接口结果。

- [ ] **Step 6：运行编译**

执行：

```bash
mvn -f apps/server-java/pom.xml -DskipTests compile
```

预期：编译通过。

- [ ] **Step 7：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/llm/service/LlmClient.java apps/server-java/src/main/java/com/intavern/llm/persistence apps/server-java/src/main/resources/mapper/llm
git commit -m "feat(java): add llm client and request logging"
```

---

## Task 4：配额、用量和生成限流

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/quota/domain/*.java`
- 新增：`apps/server-java/src/main/java/com/intavern/quota/persistence/*.java`
- 新增：`apps/server-java/src/main/resources/mapper/quota/QuotaMapper.xml`
- 新增：`apps/server-java/src/main/java/com/intavern/quota/service/QuotaService.java`
- 新增：`apps/server-java/src/main/java/com/intavern/quota/service/GenerationRateLimitService.java`
- 新增测试：`apps/server-java/src/test/java/com/intavern/quota/service/*.java`

**接口：**

- 消费：PostgreSQL `"UserQuota"`、`"UserUsageDaily"` 和 Redis。
- 产出：生成接口可调用的 `checkQuota`、`incrementUsage`、`assertAllowed`。

- [ ] **Step 1：定义 mapper**

`QuotaMapper.java`：

```java
UserQuotaRecord selectCurrentUserQuota(String userId, Instant now);
UserUsageDailyRecord selectUsage(String userId, LocalDate usageDate);
int insertUsage(UserUsageDailyRecord usage);
int incrementUsage(String userId, LocalDate usageDate, int turns, int promptTokens, int completionTokens);
```

- [ ] **Step 2：实现 quota SQL**

当前 quota 查询：

```xml
<select id="selectCurrentUserQuota" resultType="com.intavern.quota.persistence.record.UserQuotaRecord">
  SELECT
    "id", "userId", "planCode", "dailyTurnLimit", "dailyTokenLimit",
    "maxCharacterCount", "maxActiveSessionCount",
    "canUploadCustomWorld", "canUsePremiumModels",
    "effectiveFrom", "effectiveTo"
  FROM "UserQuota"
  WHERE "userId" = #{userId}
    AND "effectiveFrom" &lt;= #{now}
    AND ("effectiveTo" IS NULL OR "effectiveTo" &gt; #{now})
  ORDER BY "effectiveFrom" DESC
  LIMIT 1
</select>
```

用量 upsert 使用 PostgreSQL：

```xml
<insert id="insertUsage">
  INSERT INTO "UserUsageDaily" (
    "id", "userId", "usageDate", "turnCount", "promptTokens", "completionTokens", "createdAt", "updatedAt"
  ) VALUES (
    #{id}, #{userId}, #{usageDate}, #{turnCount}, #{promptTokens}, #{completionTokens}, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
  )
  ON CONFLICT ("userId", "usageDate") DO UPDATE SET
    "turnCount" = "UserUsageDaily"."turnCount" + EXCLUDED."turnCount",
    "promptTokens" = "UserUsageDaily"."promptTokens" + EXCLUDED."promptTokens",
    "completionTokens" = "UserUsageDaily"."completionTokens" + EXCLUDED."completionTokens",
    "updatedAt" = CURRENT_TIMESTAMP
</insert>
```

- [ ] **Step 3：实现 `QuotaService`**

规则：

- Redis plan key：`quota:<userId>:plan`，TTL 3600 秒。
- Redis usage key：`quota:<userId>:usage:<yyyy-MM-dd>`，TTL 300 秒。
- 无 `UserQuota` 时使用默认：turn 50，token 100000。
- totalTokens = promptTokens + completionTokens。
- allowed = remainingTurns > 0 且 remainingTokens > 0。
- `incrementUsage` 成功写库后删除 usage cache key。

- [ ] **Step 4：实现生成限流**

`GenerationRateLimitService.assertAllowed(userId)`：

- key：`rate:generate:<userId>:<yyyyMMddHHmm>`。
- Redis `increment`。
- 第一次 increment 后设置 TTL 70 秒。
- 计数大于 10 时抛 `GENERATION_RATE_LIMITED`。

- [ ] **Step 5：运行配额测试**

执行：

```bash
mvn -f apps/server-java/pom.xml -Dtest=QuotaServiceTest,GenerationRateLimitServiceTest test
```

预期：全部通过。

- [ ] **Step 6：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/quota apps/server-java/src/main/resources/mapper/quota apps/server-java/src/test/java/com/intavern/quota
git commit -m "feat(java): add quota and generation rate limit"
```

---

## Task 5：生成上下文和生成结果落库

**文件：**

- 修改：`apps/server-java/src/main/java/com/intavern/session/service/GameSessionService.java`
- 新增：`apps/server-java/src/main/java/com/intavern/session/domain/GenerationContext.java`
- 新增：`apps/server-java/src/main/java/com/intavern/session/domain/FinalizeGeneratedTurnCommand.java`
- 新增测试：`apps/server-java/src/test/java/com/intavern/session/service/GenerationContextTest.java`
- 新增测试：`apps/server-java/src/test/java/com/intavern/session/service/FinalizeGeneratedTurnTest.java`

**接口：**

- 消费：Phase 2 的会话详情、回合查询和写入能力。
- 产出：生成接口使用的 prompt context 和落库方法。

- [ ] **Step 1：实现 prompt 上下文**

`GameSessionService.prepareGenerationContext(sessionId, userActionType, userActionText, narrativeLength)`：

- `userActionText` 为空抛 `SESSION_INVALID_REQUEST`。
- 读取 session、character、worldTemplate、最近 10 条 turns，按 `turnNo ASC` 放入 history。
- `narrativeLength=concise`：`回复保持简洁，每段叙事不超过3句话`。
- `narrativeLength=detailed`：`提供丰富的细节描写，包括环境、感官、人物表情等`。
- 其他值：`叙事要有细节描写，分 2-3 个自然段，控制在 250 字左右`。
- 当 `roundCount >= 45` 时增加终局收束引导。
- 当 `roundCount >= 50` 时要求 `is_dead_end=true`。

- [ ] **Step 2：保留系统 prompt 核心规则**

system prompt 必须包含这些规则文本：

```text
你是一个文字 RPG 游戏的叙述者。你正在为玩家续写他/她的冒险故事。
返回的 next_options 必须至少有 2 个选项
score_changes 中每个属性变动值必须在 -3 到 +3 之间
输出必须为合法 JSON
禁止输出思考过程
```

- [ ] **Step 3：实现生成结果落库**

`finalizeGeneratedTurn(FinalizeGeneratedTurnCommand command)`：

- 使用 `LlmResponseParser` 结果。
- `score_changes` 每项 clamp 到 `[-3, 3]`。
- `attributesAfter` 从当前属性加 delta 计算。
- breakthrough true 且结果大于 10 时，上限 15。
- 非 breakthrough 属性上限 10。
- 结果下限 0。
- 插入 `"GameTurn"`，`rawLlmResponseJson={"raw": <fullContent>}`。
- 更新 `"GameSession"` 的 `roundCount`、`currentAttributesJson`、`pendingOptionsJson`、`pendingEvent`。
- 返回 `PersistedSessionTurn`，字段与 `src/types/index.ts` 的 `PersistedSessionTurn` 一致。

- [ ] **Step 4：运行生成服务测试**

执行：

```bash
mvn -f apps/server-java/pom.xml -Dtest=GenerationContextTest,FinalizeGeneratedTurnTest test
```

预期：全部通过。

- [ ] **Step 5：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/session/service/GameSessionService.java apps/server-java/src/main/java/com/intavern/session/domain/GenerationContext.java apps/server-java/src/main/java/com/intavern/session/domain/FinalizeGeneratedTurnCommand.java apps/server-java/src/test/java/com/intavern/session/service/GenerationContextTest.java apps/server-java/src/test/java/com/intavern/session/service/FinalizeGeneratedTurnTest.java
git commit -m "feat(java): add generation context and turn finalization"
```

---

## Task 6：同步生成和 SSE 流式生成接口

**文件：**

- 修改：`apps/server-java/src/main/java/com/intavern/session/api/GameSessionController.java`
- 新增：`apps/server-java/src/main/java/com/intavern/session/api/dto/GenerateTurnRequest.java`
- 新增测试：`apps/server-java/src/test/java/com/intavern/session/api/GenerateTurnControllerTest.java`

**接口：**

- 消费：`GameSessionService`、`LlmClient`、`LlmResponseParser`、`QuotaService`、`GenerationRateLimitService`。
- 产出：`POST /api/sessions/{sessionId}/generate-turn` 和 `POST /api/sessions/{sessionId}/generate-turn-stream`。

- [ ] **Step 1：定义请求 DTO**

`GenerateTurnRequest.java`：

```java
public record GenerateTurnRequest(
    @NotBlank String userActionType,
    @NotBlank String userActionText,
    String narrativeLength,
    Boolean thinkEnabled
) {}
```

`userActionType` 只允许 `OPTION` 和 `FREE_TEXT`，其他值抛 `SESSION_INVALID_REQUEST`。

- [ ] **Step 2：实现同步生成**

同步接口流程：

1. `currentUser = RequestUserContext.require()`。
2. `assertSessionOwnership(sessionId, currentUser.userId())`。
3. `rateLimitService.assertAllowed(currentUser.userId())`。
4. `quotaService.checkQuota(currentUser.userId())`，不允许时抛 `QUOTA_EXCEEDED`。
5. `context = gameSessionService.prepareGenerationContext(...)`。
6. `llmResult = llmClient.chatCompletion(...)`，temperature 1.2，max tokens 2048。
7. `parsed = llmResponseParser.parse(llmResult.content())`，解析失败抛 `LLM_PARSE_FAILED`。
8. `turn = gameSessionService.finalizeGeneratedTurn(...)`。
9. `quotaService.incrementUsage(currentUser.userId(), 1, llmResult.promptTokens(), llmResult.completionTokens())`。
10. 返回 `ApiResponse.ok(turn)`。

- [ ] **Step 3：实现 SSE 生成**

流式接口使用 `SseEmitter(120000L)`，event data 必须保持：

```json
{ "type": "chunk", "data": "..." }
{ "type": "done", "data": { "...PersistedSessionTurn" } }
{ "type": "error", "data": { "message": "..." } }
```

流式流程：

1. 认证、所有权、限流、quota 检查必须在启动异步任务前完成。
2. 异步任务里消费 `llmClient.streamChatCompletion(...)`。
3. 每个 chunk 立即 `emitter.send(SseEmitter.event().data(Map.of("type","chunk","data",chunk)))`。
4. 累积 `fullContent`。
5. `fullContent.length() < 50` 时发送 error event，不落库，不扣 quota。
6. 解析失败时发送 error event，不落库，不扣 quota。
7. 成功时调用 `finalizeGeneratedTurn`，扣 quota，发送 done event。
8. finally 调用 `emitter.complete()`。

- [ ] **Step 4：写 Controller 测试**

同步生成测试：

```java
@Test
void generateTurnChecksQuotaBeforeCallingLlm() throws Exception {
  RequestUserContext.set(new CurrentUser("user-1", "a@example.com", "USER", List.of()));
  given(quotaService.checkQuota("user-1")).willReturn(QuotaCheckResult.denied(0, 1000));

  mvc.perform(post("/api/sessions/session-1/generate-turn")
      .contentType(MediaType.APPLICATION_JSON)
      .content("{\"userActionType\":\"OPTION\",\"userActionText\":\"前进\"}"))
    .andExpect(status().isTooManyRequests())
    .andExpect(jsonPath("$.code").value("QUOTA_EXCEEDED"));

  verifyNoInteractions(llmClient);
}
```

流式生成测试覆盖 auth/quota 失败时返回 429 envelope，不创建 `SseEmitter` 异步任务。

- [ ] **Step 5：运行 Controller 测试**

执行：

```bash
mvn -f apps/server-java/pom.xml -Dtest=GenerateTurnControllerTest test
```

预期：全部通过。

- [ ] **Step 6：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/session/api/GameSessionController.java apps/server-java/src/main/java/com/intavern/session/api/dto/GenerateTurnRequest.java apps/server-java/src/test/java/com/intavern/session/api/GenerateTurnControllerTest.java
git commit -m "feat(java): expose llm generation endpoints"
```

---

## Task 7：前端 streamClient Java 错误兼容

**文件：**

- 修改：`src/services/streamClient.ts`
- 新增：`src/services/__tests__/streamClient.java-error.test.ts`

**接口：**

- 消费：Java 错误 envelope：`{ code, message, data, traceId, timestamp }`。
- 产出：SSE 请求失败时前端仍展示后端 message。

- [ ] **Step 1：写错误解析测试**

```ts
it('reads message from Java error envelope before SSE stream starts', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(JSON.stringify({
    code: 'QUOTA_EXCEEDED',
    message: '今日配额已用尽，请明天再试或升级配额计划。',
    data: null,
    traceId: 'trace-quota',
    timestamp: '2026-07-08T00:00:00Z'
  }), { status: 429, headers: { 'Content-Type': 'application/json' } })));

  const events = [];
  for await (const event of streamGenerateTurn('session-1', { userActionType: 'OPTION', userActionText: '前进' })) {
    events.push(event);
  }

  expect(events).toEqual([
    { type: 'error', data: { message: '今日配额已用尽，请明天再试或升级配额计划。' } }
  ]);
});
```

- [ ] **Step 2：修改错误解析**

`streamClient.ts` 的 `!response.ok` 分支改为：

```ts
let errMsg = `HTTP ${response.status}`;
try {
  const errBody = await response.json();
  if (typeof errBody?.message === 'string') {
    errMsg = errBody.message;
  } else if (typeof errBody?.code === 'string') {
    errMsg = errBody.code;
  }
} catch {
}
yield { type: 'error', data: { message: errMsg } };
return;
```

- [ ] **Step 3：运行前端测试**

执行：

```bash
npm test -- --run src/services/__tests__/streamClient.java-error.test.ts
npm run typecheck
```

预期：全部通过。

- [ ] **Step 4：提交**

```bash
git add src/services/streamClient.ts src/services/__tests__/streamClient.java-error.test.ts
git commit -m "fix(frontend): support Java stream error envelope"
```

---

## Task 8：Phase 3 集成验收

**文件：**

- 修改：无新增业务文件。

**接口：**

- 消费：Task 1-7 全部产物。
- 产出：Java 后台可完成会话生成、流式生成、quota 扣减和日志写入。

- [ ] **Step 1：运行测试**

执行：

```bash
mvn -f apps/server-java/pom.xml test
npm test -- --run src/services/__tests__/streamClient.java-error.test.ts
npm run typecheck
```

预期：全部通过。

- [ ] **Step 2：启动依赖和 Java 后台**

执行：

```bash
docker compose -f infra/docker-compose.yml up -d postgres redis minio create-bucket
bash scripts/db-migrate-java.sh config/local-stack.env
SPRING_PROFILES_ACTIVE=local mvn -f apps/server-java/pom.xml spring-boot:run
```

预期：`GET /api/health` 返回 `SUCCESS`。

- [ ] **Step 3：验证同步生成**

先登录并创建 session，再执行：

```bash
curl -sS http://127.0.0.1:3000/api/sessions/$SESSION_ID/generate-turn \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"userActionType":"OPTION","userActionText":"向森林深处前进","narrativeLength":"balanced","thinkEnabled":false}'
```

预期：

- `code=SUCCESS`。
- `data.storyText` 存在。
- `"GameTurn"` 新增一条记录。
- `"UserUsageDaily"` 当日 `turnCount` 增加 1。
- `"LlmRequestLog"` 新增一条 `SUCCESS` 或失败状态日志。

- [ ] **Step 4：验证流式生成**

执行：

```bash
curl -N http://127.0.0.1:3000/api/sessions/$SESSION_ID/generate-turn-stream \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"userActionType":"OPTION","userActionText":"继续探索","narrativeLength":"concise","thinkEnabled":false}'
```

预期：

- 至少收到一个 `type=chunk` event。
- 最终收到 `type=done` event。
- 成功时 `"GameTurn"` 新增记录。

- [ ] **Step 5：验证限流**

在一分钟内对同一个用户调用 11 次生成接口。

预期：第 11 次返回 HTTP 429，`code=GENERATION_RATE_LIMITED`。

- [ ] **Step 6：提交验收记录**

如果只需要记录验证：

```bash
git status --short
git commit --allow-empty -m "test(java): verify llm generation phase"
```

---

## 自查结果

- 设计覆盖：本计划覆盖同步生成、SSE 流式生成、LLM 日志、quota 检查和扣减、10/min 限流、并发保护、熔断保护。
- 暂缓内容：管理后台 LLM 日志查询、模型供应商配置页面和更复杂的分布式限流放到运维/管理后台迁移阶段。
- 兼容性：SSE event shape 保持前端 `streamClient.ts` 当前协议。
- 安全性：生成接口必须先认证、再所有权校验、再限流和 quota，失败时不调用 LLM。
- 数据一致性：只有成功解析并落库的生成结果才扣 quota；流式内容过短、解析失败或 LLM 失败不扣 quota。
- 可观测性：每次 LLM 调用都尝试写入 `"LlmRequestLog"`，日志失败不影响主流程。

---

## 执行交接

Plan complete and saved to `docs/superpowers/plans/2026-07-08-java-backend-phase3-llm-quota-generation.md`. Two execution options:

**1. Subagent-Driven（推荐）** - 每个 task 派发一个新 subagent，我在 task 之间 review，适合 LLM、quota、SSE 这种跨模块迁移。

**2. Inline Execution** - 在当前会话里使用 `superpowers:executing-plans` 执行，按 task 批量推进并设置检查点。

建议执行顺序：Phase 0 → Phase 1 → Phase 2 → Phase 3。

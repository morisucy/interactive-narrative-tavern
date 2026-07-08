# Java 后台 Phase 1 认证与用户迁移实施计划

> **给 agentic worker 的要求：** 实施本计划时必须使用 `superpowers:subagent-driven-development`（推荐）或 `superpowers:executing-plans`。所有步骤使用 checkbox（`- [ ]`）追踪。

**目标：** 在 Phase 0 的 Spring Boot 骨架上迁移 `/api/auth/*` 和用户基础资料能力，让 Java 后台能完成注册、登录、刷新、登出、当前用户查询、本地开发用户兜底和前端统一响应适配。

**架构：** 本计划以 Phase 0.5 固化后的 PostgreSQL schema 为数据库契约，Java 使用 MyBatis XML 显式 SQL 访问带双引号的 PascalCase 表名和 camelCase 字段。认证外部契约保持不变：前端仍使用 Bearer access token，refresh token 仍放在 `refresh_token` httpOnly cookie 中；Java 内部用 Spring MVC 拦截器承接认证上下文。Phase 1 的会话事实源只能是 `"AuthSession"`，Sa-Token 只作为后续权限体系的适配依赖，不签发、不存储、不校验本系统 token。

**技术栈：** Java 21、Spring Boot 3、Maven、MyBatis Plus、PostgreSQL、Redis、Sa-Token、BouncyCastle SCrypt、React/Vite、TypeScript。

## 全局约束

- 本计划必须在 Phase 0 和 Phase 0.5 已完成后执行。
- 不删除 `apps/api`；NestJS 继续作为认证行为参考。
- 数据库结构变更必须通过 Java/Flyway 迁移脚本进入，不允许再用 Prisma push 修补本地库。
- Java 认证必须兼容现有密码格式：`scrypt$<hex-salt>$<hex-digest>`。
- Java 认证必须兼容现有 token 存储：`AuthSession.sessionTokenHash` 和 `AuthSession.refreshTokenHash` 都是 SHA-256 hex。
- `"AuthSession"` 是 Phase 1 唯一登录态事实源；业务代码禁止直接调用 `StpUtil.login()`、`StpUtil.logout()`、`StpUtil.checkLogin()` 或依赖 Sa-Token 内部 session 判断登录态。
- Sa-Token 如需参与鉴权，只能通过 `docs/migration/java-auth-session-decision.md` 中定义的 AuthSession-backed adapter 读取当前用户和权限。
- access token 原始值长度保持 32 bytes base64url。
- refresh token 原始值长度保持 48 bytes base64url。
- access token 有效期保持 24 小时。
- refresh token 有效期保持 7 天。
- refresh cookie 必须为 `httpOnly=true`、`sameSite=Strict`、`path=/api/auth`、`maxAge=7 days`，生产环境 `secure=true`。
- 登录失败锁定从 NestJS 内存 Map 改为 Redis：同一 email 15 分钟内失败 5 次后锁定 15 分钟。
- `/api/dev/bootstrap-user` 只能在 `local`、`dev`、`test` profile 下注册，不能在生产 profile 下注册。
- `/api/users/:userId/saves` 在 Phase 1 只提供过渡响应，真实会话数据查询由 Phase 2 接管。
- 前端必须同时兼容 NestJS 直出响应和 Java 统一 envelope 响应。
- 如果 `.kiro/` 作为无关未跟踪目录存在，不要触碰它。

---

## 依赖输入

Phase 0 必须已经提供以下文件和类型：

- `apps/server-java/pom.xml`
- `apps/server-java/src/main/java/com/intavern/common/api/ApiResponse.java`
- `apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java`
- `apps/server-java/src/main/java/com/intavern/common/error/BusinessException.java`
- `apps/server-java/src/main/java/com/intavern/common/web/TraceIdFilter.java`
- `apps/server-java/src/main/java/com/intavern/config/AppProperties.java`
- `apps/server-java/src/main/resources/application.yml`

本计划会复用 `ApiResponse.ok(data)`、`BusinessException(ErrorCode)`、`TraceIdFilter`、Phase 0 的健康检查和 Phase 0.5 的 Java 数据库迁移脚本。

## 文件结构

新增 Java 文件：

- `apps/server-java/src/main/java/com/intavern/common/security/CurrentUser.java`：当前登录用户上下文值对象。
- `apps/server-java/src/main/java/com/intavern/common/security/RequestUserContext.java`：基于 `ThreadLocal` 的请求级用户上下文。
- `apps/server-java/src/main/java/com/intavern/common/security/AuthRequired.java`：需要登录的方法标记。
- `apps/server-java/src/main/java/com/intavern/common/security/AdminRequired.java`：需要管理员角色的方法标记。
- `apps/server-java/src/main/java/com/intavern/common/security/BearerAuthInterceptor.java`：Bearer token 解析、会话校验、上下文写入。
- `apps/server-java/src/main/java/com/intavern/common/security/WebMvcSecurityConfig.java`：注册认证拦截器。
- `apps/server-java/src/main/java/com/intavern/common/id/EntityIdGenerator.java`：Java 新增数据使用 UUID 字符串主键。
- `apps/server-java/src/main/java/com/intavern/auth/api/AuthController.java`：`/api/auth/*` 控制器。
- `apps/server-java/src/main/java/com/intavern/auth/api/dto/LoginRequest.java`：登录请求。
- `apps/server-java/src/main/java/com/intavern/auth/api/dto/RegisterRequest.java`：注册请求。
- `apps/server-java/src/main/java/com/intavern/auth/api/vo/AuthResponse.java`：登录、注册、刷新响应。
- `apps/server-java/src/main/java/com/intavern/auth/api/vo/AuthMeResponse.java`：当前登录态响应。
- `apps/server-java/src/main/java/com/intavern/auth/api/vo/AuthSessionPayload.java`：会话响应片段。
- `apps/server-java/src/main/java/com/intavern/auth/api/vo/PersistedUser.java`：前端用户响应。
- `apps/server-java/src/main/java/com/intavern/auth/api/vo/UserCapabilities.java`：角色、权限、功能、菜单和额度响应。
- `apps/server-java/src/main/java/com/intavern/auth/api/vo/CapabilityMenu.java`：菜单响应。
- `apps/server-java/src/main/java/com/intavern/auth/api/vo/CapabilityQuota.java`：额度响应。
- `apps/server-java/src/main/java/com/intavern/auth/api/vo/LogoutResponse.java`：登出响应。
- `apps/server-java/src/main/java/com/intavern/auth/domain/AuthResult.java`：内部认证结果，包含前端响应和 refresh token。
- `apps/server-java/src/main/java/com/intavern/auth/domain/AuthenticatedSession.java`：认证后的 session 和 user。
- `apps/server-java/src/main/java/com/intavern/auth/domain/RequestMeta.java`：IP、UA、设备信息。
- `apps/server-java/src/main/java/com/intavern/auth/domain/SessionTokens.java`：新签发 token 集合。
- `apps/server-java/src/main/java/com/intavern/auth/service/AuthService.java`：认证业务服务。
- `apps/server-java/src/main/java/com/intavern/auth/service/LoginLockoutService.java`：Redis 登录失败锁定。
- `apps/server-java/src/main/java/com/intavern/auth/service/PasswordHasher.java`：密码哈希接口。
- `apps/server-java/src/main/java/com/intavern/auth/service/ScryptPasswordHasher.java`：兼容 Node `scryptSync` 的实现。
- `apps/server-java/src/main/java/com/intavern/auth/service/TokenService.java`：token 生成和 SHA-256 哈希。
- `apps/server-java/src/main/java/com/intavern/auth/service/RefreshCookieFactory.java`：refresh cookie 生成和清理。
- `apps/server-java/src/main/java/com/intavern/auth/persistence/AuthUserMapper.java`：用户、资料、能力查询和写入 mapper。
- `apps/server-java/src/main/java/com/intavern/auth/persistence/AuthSessionMapper.java`：认证会话 mapper。
- `apps/server-java/src/main/java/com/intavern/auth/persistence/record/AuthUserRecord.java`：用户基础记录。
- `apps/server-java/src/main/java/com/intavern/auth/persistence/record/AuthSessionRecord.java`：会话记录。
- `apps/server-java/src/main/java/com/intavern/auth/persistence/record/RolePermissionRecord.java`：角色权限记录。
- `apps/server-java/src/main/java/com/intavern/auth/persistence/record/FeatureFlagRecord.java`：功能开关记录。
- `apps/server-java/src/main/java/com/intavern/auth/persistence/record/QuotaPlanRecord.java`：额度记录。
- `apps/server-java/src/main/java/com/intavern/auth/persistence/record/AdminMenuRecord.java`：菜单记录。
- `apps/server-java/src/main/java/com/intavern/user/api/UserController.java`：用户基础资料接口。
- `apps/server-java/src/main/java/com/intavern/user/api/dto/UpdateProfileRequest.java`：更新资料请求。
- `apps/server-java/src/main/java/com/intavern/user/api/vo/UserSavesResponse.java`：Phase 1 过渡存档列表响应。
- `apps/server-java/src/main/java/com/intavern/user/service/UserService.java`：用户资料服务。
- `apps/server-java/src/main/java/com/intavern/dev/DevBootstrapController.java`：本地开发用户兜底接口。
- `apps/server-java/src/main/resources/mapper/auth/AuthUserMapper.xml`：显式 SQL。
- `apps/server-java/src/main/resources/mapper/auth/AuthSessionMapper.xml`：显式 SQL。

修改 Java 文件：

- `apps/server-java/pom.xml`：增加 MyBatis、PostgreSQL、Redis、Sa-Token、BouncyCastle 依赖。
- `apps/server-java/src/main/resources/application.yml`：增加 datasource、redis、mybatis-plus、sa-token、auth 配置。
- `apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java`：增加认证和用户错误码。
- `apps/server-java/src/main/java/com/intavern/config/AppProperties.java`：增加认证、cookie、默认本地用户配置。

新增前端测试和修改：

- `src/services/apiClient.ts`：支持 Java `ApiResponse<T>` envelope，并保留 NestJS 直出兼容。
- `src/services/authClient.ts`：refresh 直连 fetch 支持 envelope。
- `src/services/sessionPersistence.ts`：`bootstrapLocalUser()` 显式 `skipAuth: true`。
- `src/services/__tests__/apiClient.envelope.test.ts`：前端响应解包测试。
- `src/services/__tests__/authClient.refresh.test.ts`：refresh envelope 兼容测试。

新增 Java 测试：

- `apps/server-java/src/test/java/com/intavern/auth/service/ScryptPasswordHasherTest.java`
- `apps/server-java/src/test/java/com/intavern/auth/service/TokenServiceTest.java`
- `apps/server-java/src/test/java/com/intavern/auth/service/LoginLockoutServiceTest.java`
- `apps/server-java/src/test/java/com/intavern/auth/service/RefreshCookieFactoryTest.java`
- `apps/server-java/src/test/java/com/intavern/auth/api/AuthControllerTest.java`
- `apps/server-java/src/test/java/com/intavern/user/api/UserControllerTest.java`
- `apps/server-java/src/test/java/com/intavern/dev/DevBootstrapControllerTest.java`

---

## Task 1：认证依赖、配置和错误码

**文件：**

- 修改：`apps/server-java/pom.xml`
- 修改：`apps/server-java/src/main/resources/application.yml`
- 修改：`apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java`
- 修改：`apps/server-java/src/main/java/com/intavern/config/AppProperties.java`

**接口：**

- 消费：Phase 0 的 `ErrorCode`、`BusinessException`、`AppProperties`。
- 产出：后续任务可直接使用 datasource、Redis、MyBatis、Sa-Token 和认证错误码。

- [ ] **Step 1：扩展 Maven 依赖**

在 `apps/server-java/pom.xml` 的 `<properties>` 增加：

```xml
<mybatis-plus.version>3.5.9</mybatis-plus.version>
<sa-token.version>1.39.0</sa-token.version>
<bcprov.version>1.78.1</bcprov.version>
```

在 `<dependencies>` 增加：

```xml
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-jdbc</artifactId>
</dependency>
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-data-redis</artifactId>
</dependency>
<dependency>
  <groupId>com.baomidou</groupId>
  <artifactId>mybatis-plus-spring-boot3-starter</artifactId>
  <version>${mybatis-plus.version}</version>
</dependency>
<dependency>
  <groupId>org.postgresql</groupId>
  <artifactId>postgresql</artifactId>
  <scope>runtime</scope>
</dependency>
<dependency>
  <groupId>cn.dev33</groupId>
  <artifactId>sa-token-spring-boot3-starter</artifactId>
  <version>${sa-token.version}</version>
</dependency>
<dependency>
  <groupId>org.bouncycastle</groupId>
  <artifactId>bcprov-jdk18on</artifactId>
  <version>${bcprov.version}</version>
</dependency>
```

- [ ] **Step 2：扩展 Spring 配置**

在 `apps/server-java/src/main/resources/application.yml` 合并以下配置：

```yaml
spring:
  datasource:
    url: ${SPRING_DATASOURCE_URL:jdbc:postgresql://127.0.0.1:5432/intavern}
    username: ${SPRING_DATASOURCE_USERNAME:intavern}
    password: ${SPRING_DATASOURCE_PASSWORD:intavern_local_dev}
    driver-class-name: org.postgresql.Driver
  data:
    redis:
      url: ${SPRING_DATA_REDIS_URL:redis://127.0.0.1:6379}

mybatis-plus:
  mapper-locations: classpath*:mapper/**/*.xml
  configuration:
    map-underscore-to-camel-case: false

sa-token:
  token-name: Authorization
  timeout: 86400
  active-timeout: -1
  is-concurrent: true
  is-share: false
  token-style: random-64
  is-log: false

intavern:
  auth:
    access-token-ttl-seconds: ${AUTH_ACCESS_TOKEN_TTL_SECONDS:86400}
    refresh-token-ttl-seconds: ${AUTH_REFRESH_TOKEN_TTL_SECONDS:604800}
    failed-login-limit: ${AUTH_FAILED_LOGIN_LIMIT:5}
    failed-login-window-seconds: ${AUTH_FAILED_LOGIN_WINDOW_SECONDS:900}
    failed-login-lock-seconds: ${AUTH_FAILED_LOGIN_LOCK_SECONDS:900}
  cookie:
    secure: ${AUTH_COOKIE_SECURE:false}
  dev-user:
    email: ${DEV_USER_EMAIL:local-player@intavern.local}
    display-name: ${DEV_USER_DISPLAY_NAME:Local Player}
```

- [ ] **Step 3：扩展错误码**

在 `ErrorCode.java` 增加以下枚举项，HTTP 状态码和 message 必须保持如下：

```java
AUTH_INVALID_CREDENTIALS(401, "AUTH_INVALID_CREDENTIALS", "邮箱或密码错误"),
AUTH_TOKEN_MISSING(401, "AUTH_TOKEN_MISSING", "缺少认证令牌"),
AUTH_TOKEN_INVALID(401, "AUTH_TOKEN_INVALID", "认证令牌无效或已过期"),
AUTH_REFRESH_TOKEN_INVALID(401, "AUTH_REFRESH_TOKEN_INVALID", "刷新令牌无效或已过期"),
AUTH_ACCOUNT_LOCKED(429, "AUTH_ACCOUNT_LOCKED", "登录失败次数过多，账号已临时锁定"),
AUTH_USER_DISABLED(403, "AUTH_USER_DISABLED", "当前用户状态不可登录"),
AUTH_EMAIL_REGISTERED(409, "AUTH_EMAIL_REGISTERED", "邮箱已被注册"),
AUTH_ADMIN_REQUIRED(403, "AUTH_ADMIN_REQUIRED", "需要管理员权限"),
USER_NOT_FOUND(404, "USER_NOT_FOUND", "用户不存在"),
USER_PROFILE_INVALID(400, "USER_PROFILE_INVALID", "用户资料不合法"),
USER_FORBIDDEN(403, "USER_FORBIDDEN", "只能访问自己的用户资源");
```

- [ ] **Step 4：扩展类型化配置**

在 `AppProperties.java` 增加以下 nested record：

```java
public record Auth(
    long accessTokenTtlSeconds,
    long refreshTokenTtlSeconds,
    int failedLoginLimit,
    long failedLoginWindowSeconds,
    long failedLoginLockSeconds
) {}

public record Cookie(boolean secure) {}

public record DevUser(String email, String displayName) {}
```

`AppProperties` 构造参数增加：

```java
Auth auth,
Cookie cookie,
DevUser devUser
```

- [ ] **Step 5：运行配置编译验证**

执行：

```bash
mvn -f apps/server-java/pom.xml test
```

预期：依赖解析成功；如果 Phase 0 的 datasource health test 依赖本地 PostgreSQL，未启动数据库时只允许健康检查测试失败，不允许编译失败。

- [ ] **Step 6：提交**

```bash
git add apps/server-java/pom.xml apps/server-java/src/main/resources/application.yml apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java apps/server-java/src/main/java/com/intavern/config/AppProperties.java
git commit -m "feat(java): add auth dependencies and config"
```

---

## Task 2：密码、token、cookie 和锁定基础能力

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/common/id/EntityIdGenerator.java`
- 新增：`apps/server-java/src/main/java/com/intavern/auth/domain/SessionTokens.java`
- 新增：`apps/server-java/src/main/java/com/intavern/auth/service/PasswordHasher.java`
- 新增：`apps/server-java/src/main/java/com/intavern/auth/service/ScryptPasswordHasher.java`
- 新增：`apps/server-java/src/main/java/com/intavern/auth/service/TokenService.java`
- 新增：`apps/server-java/src/main/java/com/intavern/auth/service/RefreshCookieFactory.java`
- 新增：`apps/server-java/src/main/java/com/intavern/auth/service/LoginLockoutService.java`
- 新增：`apps/server-java/src/test/java/com/intavern/auth/service/ScryptPasswordHasherTest.java`
- 新增：`apps/server-java/src/test/java/com/intavern/auth/service/TokenServiceTest.java`
- 新增：`apps/server-java/src/test/java/com/intavern/auth/service/RefreshCookieFactoryTest.java`
- 新增：`apps/server-java/src/test/java/com/intavern/auth/service/LoginLockoutServiceTest.java`

**接口：**

- 消费：`AppProperties.auth()`、`AppProperties.cookie()`、`StringRedisTemplate`。
- 产出：`PasswordHasher`、`TokenService`、`RefreshCookieFactory`、`LoginLockoutService` 供 `AuthService` 使用。

- [ ] **Step 1：写密码兼容测试**

创建 `ScryptPasswordHasherTest.java`，核心测试必须包含这个 Node.js 兼容向量：

```java
@Test
void verifiesExistingNodeScryptHash() {
  PasswordHasher hasher = new ScryptPasswordHasher();

  boolean ok = hasher.verify(
      "Password123!",
      "scrypt$00112233445566778899aabbccddeeff$f0ab4ee4112b4a9650d0b401b5eb598c5612e4d378d43efda3008cf47039c7b47963ca976619b326982b09ccdfafc10e2cce2520c322a1513ceded334b7cc25a"
  );

  assertThat(ok).isTrue();
}
```

再增加非法格式测试：

```java
@Test
void rejectsUnsupportedHashFormat() {
  PasswordHasher hasher = new ScryptPasswordHasher();

  assertThat(hasher.verify("Password123!", "bcrypt$abc")).isFalse();
  assertThat(hasher.verify("Password123!", "scrypt$onlysalt")).isFalse();
}
```

- [ ] **Step 2：实现密码哈希接口**

创建 `PasswordHasher.java`：

```java
package com.intavern.auth.service;

public interface PasswordHasher {
  String hash(String rawPassword);

  boolean verify(String rawPassword, String storedHash);
}
```

创建 `ScryptPasswordHasher.java`，参数必须为 `N=16384`、`r=8`、`p=1`、`dkLen=64`，salt 用 16 bytes random 的 hex 字符串，SCrypt 的 salt 输入使用这个 hex 字符串的 UTF-8 bytes：

```java
package com.intavern.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import org.bouncycastle.crypto.generators.SCrypt;
import org.bouncycastle.util.encoders.Hex;
import org.springframework.stereotype.Component;

@Component
public class ScryptPasswordHasher implements PasswordHasher {
  private static final int COST = 16_384;
  private static final int BLOCK_SIZE = 8;
  private static final int PARALLELIZATION = 1;
  private static final int KEY_LENGTH = 64;
  private static final SecureRandom RANDOM = new SecureRandom();

  @Override
  public String hash(String rawPassword) {
    byte[] saltBytes = new byte[16];
    RANDOM.nextBytes(saltBytes);
    String salt = Hex.toHexString(saltBytes);
    String digest = Hex.toHexString(derive(rawPassword, salt));
    return "scrypt$" + salt + "$" + digest;
  }

  @Override
  public boolean verify(String rawPassword, String storedHash) {
    String[] parts = storedHash == null ? new String[0] : storedHash.split("\\$");
    if (parts.length != 3 || !"scrypt".equals(parts[0]) || parts[1].isBlank() || parts[2].isBlank()) {
      return false;
    }
    byte[] actual = derive(rawPassword, parts[1]);
    byte[] expected;
    try {
      expected = Hex.decode(parts[2]);
    } catch (RuntimeException ex) {
      return false;
    }
    return MessageDigest.isEqual(actual, expected);
  }

  private byte[] derive(String rawPassword, String salt) {
    return SCrypt.generate(
        rawPassword.getBytes(StandardCharsets.UTF_8),
        salt.getBytes(StandardCharsets.UTF_8),
        COST,
        BLOCK_SIZE,
        PARALLELIZATION,
        KEY_LENGTH
    );
  }
}
```

- [ ] **Step 3：写 token 测试**

创建 `TokenServiceTest.java`，验证 access/refresh 长度、过期时间和 SHA-256 hash：

```java
@Test
void createsSessionTokensWithCompatibleTtlAndHash() {
  TokenService service = new TokenService();
  Instant now = Instant.parse("2026-07-08T00:00:00Z");

  SessionTokens tokens = service.createSessionTokens(now);

  assertThat(Base64.getUrlDecoder().decode(tokens.accessToken())).hasSize(32);
  assertThat(Base64.getUrlDecoder().decode(tokens.refreshToken())).hasSize(48);
  assertThat(tokens.accessTokenExpiresAt()).isEqualTo(now.plus(Duration.ofHours(24)));
  assertThat(tokens.refreshTokenExpiresAt()).isEqualTo(now.plus(Duration.ofDays(7)));
  assertThat(tokens.expiresAt()).isEqualTo(tokens.refreshTokenExpiresAt());
  assertThat(tokens.accessTokenHash()).isEqualTo(service.sha256Hex(tokens.accessToken()));
  assertThat(tokens.refreshTokenHash()).isEqualTo(service.sha256Hex(tokens.refreshToken()));
}
```

- [ ] **Step 4：实现 `SessionTokens` 和 `TokenService`**

创建 `SessionTokens.java`：

```java
package com.intavern.auth.domain;

import java.time.Instant;

public record SessionTokens(
    String accessToken,
    String refreshToken,
    String accessTokenHash,
    String refreshTokenHash,
    Instant accessTokenExpiresAt,
    Instant refreshTokenExpiresAt,
    Instant expiresAt
) {}
```

创建 `TokenService.java`：

```java
package com.intavern.auth.service;

import com.intavern.auth.domain.SessionTokens;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import org.bouncycastle.util.encoders.Hex;
import org.springframework.stereotype.Service;

@Service
public class TokenService {
  private static final SecureRandom RANDOM = new SecureRandom();

  public SessionTokens createSessionTokens(Instant now) {
    String accessToken = randomBase64Url(32);
    String refreshToken = randomBase64Url(48);
    Instant accessExpiresAt = now.plus(Duration.ofHours(24));
    Instant refreshExpiresAt = now.plus(Duration.ofDays(7));
    return new SessionTokens(
        accessToken,
        refreshToken,
        sha256Hex(accessToken),
        sha256Hex(refreshToken),
        accessExpiresAt,
        refreshExpiresAt,
        refreshExpiresAt
    );
  }

  public String sha256Hex(String value) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      return Hex.toHexString(digest.digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    } catch (java.security.NoSuchAlgorithmException ex) {
      throw new IllegalStateException("SHA-256 algorithm is unavailable", ex);
    }
  }

  private String randomBase64Url(int byteLength) {
    byte[] bytes = new byte[byteLength];
    RANDOM.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }
}
```

- [ ] **Step 5：写 cookie 工厂测试并实现**

测试断言：

```java
@Test
void createsRefreshCookieCompatibleWithNestJsContract() {
  RefreshCookieFactory factory = new RefreshCookieFactory(false);

  ResponseCookie cookie = factory.create("refresh-token-value");

  assertThat(cookie.getName()).isEqualTo("refresh_token");
  assertThat(cookie.getValue()).isEqualTo("refresh-token-value");
  assertThat(cookie.isHttpOnly()).isTrue();
  assertThat(cookie.isSecure()).isFalse();
  assertThat(cookie.getSameSite()).isEqualTo("Strict");
  assertThat(cookie.getPath()).isEqualTo("/api/auth");
  assertThat(cookie.getMaxAge()).isEqualTo(Duration.ofDays(7));
}
```

实现 `RefreshCookieFactory.java`：

```java
package com.intavern.auth.service;

import java.time.Duration;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class RefreshCookieFactory {
  private final boolean secure;

  public RefreshCookieFactory(com.intavern.config.AppProperties properties) {
    this(properties.cookie().secure());
  }

  RefreshCookieFactory(boolean secure) {
    this.secure = secure;
  }

  public ResponseCookie create(String refreshToken) {
    return ResponseCookie.from("refresh_token", refreshToken)
        .httpOnly(true)
        .secure(secure)
        .sameSite("Strict")
        .path("/api/auth")
        .maxAge(Duration.ofDays(7))
        .build();
  }

  public ResponseCookie clear() {
    return ResponseCookie.from("refresh_token", "")
        .httpOnly(true)
        .secure(secure)
        .sameSite("Strict")
        .path("/api/auth")
        .maxAge(Duration.ZERO)
        .build();
  }
}
```

- [ ] **Step 6：写 Redis 锁定测试并实现**

`LoginLockoutServiceTest` 使用 `@MockBean StringRedisTemplate` 或 `MockRedisConnectionFactory`，覆盖三个行为：

```java
@Test
void locksEmailAfterFiveFailuresForFifteenMinutes() {
  LoginLockoutService service = new LoginLockoutService(redisTemplate, 5, Duration.ofMinutes(15), Duration.ofMinutes(15));

  service.recordFailedLogin("Player@Example.com");
  service.recordFailedLogin("player@example.com");
  service.recordFailedLogin("player@example.com");
  service.recordFailedLogin("player@example.com");
  service.recordFailedLogin("player@example.com");

  assertThat(service.isLocked("player@example.com")).isTrue();
}
```

实现规则：

- email key 使用 `lowercase(trim(email))` 后的 SHA-256 hex。
- 计数 key：`auth:login:fail:<hash>`。
- 锁定 key：`auth:login:lock:<hash>`。
- 每次失败对计数 key 做 `increment`。
- 第一次失败设置计数 key TTL 为 15 分钟。
- 第 5 次失败设置锁定 key TTL 为 15 分钟。
- 登录成功调用 `clear(email)` 删除两个 key。

- [ ] **Step 7：运行基础能力测试**

执行：

```bash
mvn -f apps/server-java/pom.xml -Dtest=ScryptPasswordHasherTest,TokenServiceTest,RefreshCookieFactoryTest,LoginLockoutServiceTest test
```

预期：全部通过。

- [ ] **Step 8：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/common/id apps/server-java/src/main/java/com/intavern/auth/domain/SessionTokens.java apps/server-java/src/main/java/com/intavern/auth/service apps/server-java/src/test/java/com/intavern/auth/service
git commit -m "feat(java): add auth token and password primitives"
```

---

## Task 3：认证持久层和 PostgreSQL 双引号 SQL

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/auth/persistence/AuthUserMapper.java`
- 新增：`apps/server-java/src/main/java/com/intavern/auth/persistence/AuthSessionMapper.java`
- 新增：`apps/server-java/src/main/java/com/intavern/auth/persistence/record/*.java`
- 新增：`apps/server-java/src/main/resources/mapper/auth/AuthUserMapper.xml`
- 新增：`apps/server-java/src/main/resources/mapper/auth/AuthSessionMapper.xml`

**接口：**

- 消费：Phase 0.5 Java baseline schema 中的 `"User"`、`"PlayerProfile"`、`"UserAuthProvider"`、`"AuthSession"`、`"RoleDefinition"`、`"Permission"`、`"FeatureFlag"`、`"QuotaPlan"`、`"AdminMenu"`。
- 产出：`AuthUserMapper` 和 `AuthSessionMapper` 供 `AuthService`、`UserService`、`DevBootstrapController` 使用。

- [ ] **Step 1：定义 record 类型**

创建 `AuthUserRecord.java`：

```java
package com.intavern.auth.persistence.record;

public record AuthUserRecord(
    String id,
    String email,
    String nickname,
    String passwordHash,
    String role,
    String status,
    String profileDisplayName,
    String profileLocale,
    String profileTimezone,
    String avatarUrl
) {}
```

创建 `AuthSessionRecord.java`：

```java
package com.intavern.auth.persistence.record;

import java.time.Instant;

public record AuthSessionRecord(
    String id,
    String userId,
    String sessionTokenHash,
    String refreshTokenHash,
    String deviceInfoJson,
    String ipAddress,
    String userAgent,
    String status,
    Instant expiresAt,
    Instant accessTokenExpiresAt,
    Instant lastActiveAt
) {}
```

创建能力相关 record：

```java
public record RolePermissionRecord(String roleCode, String permissionCode) {}
public record FeatureFlagRecord(String code, boolean defaultEnabled, Boolean assignedEnabled) {}
public record QuotaPlanRecord(String planCode, String planName, int dailyTurnLimit, int dailyTokenLimit, int maxCharacterCount, int maxActiveSessionCount, boolean canUploadCustomWorld, boolean canUsePremiumModels, java.time.Instant effectiveFrom, java.time.Instant effectiveTo) {}
public record AdminMenuRecord(String code, String name, String path, String icon, String parentId, String menuType, int sortNo, String requiredPermissionCode) {}
```

- [ ] **Step 2：定义 mapper 接口**

`AuthUserMapper.java` 必须包含：

```java
AuthUserRecord selectByEmail(String email);
AuthUserRecord selectById(String id);
int insertUser(AuthUserRecord user);
int insertUserAuthProvider(String id, String userId, String provider, String providerUserId);
int insertPlayerProfile(String id, String userId, String displayName);
int updateProfile(String userId, String nickname, String displayName, String locale, String timezone);
List<RolePermissionRecord> selectRolePermissions(String userId);
List<FeatureFlagRecord> selectFeatureFlags(String userId);
QuotaPlanRecord selectCurrentQuota(String userId);
List<AdminMenuRecord> selectVisibleMenus();
```

`AuthSessionMapper.java` 必须包含：

```java
int insert(AuthSessionRecord session);
int rotate(String id, String sessionTokenHash, String refreshTokenHash, String deviceInfoJson, String ipAddress, String userAgent, Instant expiresAt, Instant accessTokenExpiresAt, Instant lastActiveAt);
AuthSessionRecord selectByAccessTokenHash(String sessionTokenHash);
AuthSessionRecord selectByRefreshTokenHash(String refreshTokenHash);
int revoke(String id, Instant lastActiveAt);
int touch(String id, Instant lastActiveAt);
```

- [ ] **Step 3：实现用户 SQL**

`AuthUserMapper.xml` 中所有表名和 camelCase 字段必须双引号包裹。核心 SQL 必须使用以下结构：

```xml
<select id="selectByEmail" resultType="com.intavern.auth.persistence.record.AuthUserRecord">
  SELECT
    u."id",
    u."email",
    u."nickname",
    u."passwordHash",
    u."role"::text AS "role",
    u."status"::text AS "status",
    p."displayName" AS "profileDisplayName",
    p."locale" AS "profileLocale",
    p."timezone" AS "profileTimezone",
    p."avatarUrl"
  FROM "User" u
  LEFT JOIN "PlayerProfile" p ON p."userId" = u."id"
  WHERE lower(u."email") = lower(#{email})
  LIMIT 1
</select>
```

插入用户必须显式写入 `id`、`email`、`nickname`、`passwordHash`、`role`、`status`、`registerSource`、`createdAt`、`updatedAt`：

```xml
<insert id="insertUser">
  INSERT INTO "User" (
    "id", "email", "nickname", "passwordHash", "role", "status", "registerSource", "createdAt", "updatedAt"
  ) VALUES (
    #{id},
    #{email},
    #{nickname},
    #{passwordHash},
    CAST(#{role} AS "UserRole"),
    CAST(#{status} AS "UserStatus"),
    CAST('LOCAL' AS "RegisterSource"),
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
  )
</insert>
```

可见菜单查询必须保留 NestJS 过滤语义：

```xml
<select id="selectVisibleMenus" resultType="com.intavern.auth.persistence.record.AdminMenuRecord">
  SELECT
    "code", "name", "path", "icon", "parentId",
    "menuType"::text AS "menuType",
    "sortNo",
    "requiredPermissionCode"
  FROM "AdminMenu"
  WHERE "isVisible" = true
  ORDER BY "sortNo" ASC, "createdAt" ASC
</select>
```

- [ ] **Step 4：实现 session SQL**

`AuthSessionMapper.xml` 必须使用 Phase 0.5 Java baseline schema 的 `accessTokenExpiresAt`。如果真实数据库缺少该列，停止执行本阶段，先回到 Phase 0.5 为该列补充 Flyway migration；不要运行 Prisma push 修补数据库。

核心查询：

```xml
<select id="selectByAccessTokenHash" resultType="com.intavern.auth.persistence.record.AuthSessionRecord">
  SELECT
    "id", "userId", "sessionTokenHash", "refreshTokenHash",
    "deviceInfo"::text AS "deviceInfoJson",
    "ipAddress", "userAgent", "status"::text AS "status",
    "expiresAt", "accessTokenExpiresAt", "lastActiveAt"
  FROM "AuthSession"
  WHERE "sessionTokenHash" = #{sessionTokenHash}
  LIMIT 1
</select>
```

插入会话：

```xml
<insert id="insert">
  INSERT INTO "AuthSession" (
    "id", "userId", "sessionTokenHash", "refreshTokenHash", "deviceInfo",
    "ipAddress", "userAgent", "status", "expiresAt", "accessTokenExpiresAt",
    "lastActiveAt", "createdAt", "updatedAt"
  ) VALUES (
    #{id}, #{userId}, #{sessionTokenHash}, #{refreshTokenHash},
    CAST(#{deviceInfoJson} AS jsonb),
    #{ipAddress}, #{userAgent}, CAST(#{status} AS "AuthSessionStatus"),
    #{expiresAt}, #{accessTokenExpiresAt}, #{lastActiveAt},
    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
  )
</insert>
```

- [ ] **Step 5：增加数据库列预检命令**

执行本地栈后运行：

```bash
docker compose -f infra/docker-compose.yml up -d postgres redis
bash scripts/db-migrate-java.sh config/local-stack.env
docker exec intavern-postgres psql -U intavern -d intavern -c "SELECT column_name FROM information_schema.columns WHERE table_name = 'AuthSession' AND column_name = 'accessTokenExpiresAt';"
```

预期：输出包含 `accessTokenExpiresAt`。

- [ ] **Step 6：运行 mapper 编译验证**

执行：

```bash
mvn -f apps/server-java/pom.xml -DskipTests compile
```

预期：mapper 接口、record 和 XML 均能被编译或资源扫描识别。

- [ ] **Step 7：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/auth/persistence apps/server-java/src/main/resources/mapper/auth
git commit -m "feat(java): add auth persistence mappers"
```

---

## Task 4：认证服务和 `/api/auth/*` 控制器

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/auth/api/AuthController.java`
- 新增：`apps/server-java/src/main/java/com/intavern/auth/api/dto/*.java`
- 新增：`apps/server-java/src/main/java/com/intavern/auth/api/vo/*.java`
- 新增：`apps/server-java/src/main/java/com/intavern/auth/domain/AuthResult.java`
- 新增：`apps/server-java/src/main/java/com/intavern/auth/domain/AuthenticatedSession.java`
- 新增：`apps/server-java/src/main/java/com/intavern/auth/domain/RequestMeta.java`
- 新增：`apps/server-java/src/main/java/com/intavern/auth/service/AuthService.java`
- 新增：`apps/server-java/src/test/java/com/intavern/auth/api/AuthControllerTest.java`

**接口：**

- 消费：Task 2 的密码/token/cookie/锁定服务，Task 3 的 mapper。
- 产出：前端可调用的 `/api/auth/register`、`/api/auth/login`、`/api/auth/refresh`、`/api/auth/logout`、`/api/auth/me`。

- [ ] **Step 1：定义请求 DTO**

`LoginRequest.java`：

```java
package com.intavern.auth.api.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
    @Email @NotBlank String email,
    @NotBlank String password
) {}
```

`RegisterRequest.java`：

```java
package com.intavern.auth.api.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
    @Email @NotBlank String email,
    @NotBlank
    @Size(min = 8)
    @Pattern(regexp = ".*[A-Z].*")
    @Pattern(regexp = ".*\\d.*")
    @Pattern(regexp = ".*[!@#$%^&*].*")
    String password,
    @NotBlank @Size(min = 2, max = 30) String nickname
) {}
```

- [ ] **Step 2：定义响应 VO**

`AuthResponse`、`AuthMeResponse` 字段必须与 `src/types/index.ts` 保持一致：

```java
public record AuthResponse(
    String accessToken,
    AuthSessionPayload session,
    PersistedUser user,
    UserCapabilities capabilities
) {}

public record AuthMeResponse(
    boolean authenticated,
    AuthSessionPayload session,
    PersistedUser user,
    UserCapabilities capabilities
) {}

public record AuthSessionPayload(String sessionId, java.time.Instant expiresAt, java.time.Instant lastActiveAt) {}
public record PersistedUser(String userId, String email, String nickname, String gender, String role, String status, UserProfile profile) {}
public record UserProfile(String displayName, String locale, String timezone, String avatarUrl) {}
public record LogoutResponse(boolean ok) {}
```

能力响应：

```java
public record UserCapabilities(
    java.util.List<String> roles,
    java.util.List<String> permissionCodes,
    java.util.Map<String, Boolean> featureFlags,
    java.util.List<String> enabledFeatures,
    CapabilityQuota currentQuota,
    java.util.List<CapabilityMenu> menus
) {}
```

- [ ] **Step 3：写 controller 测试**

`AuthControllerTest` 使用 `@WebMvcTest(AuthController.class)`，mock `AuthService` 和 `RefreshCookieFactory`，覆盖：

```java
@Test
void loginReturnsEnvelopeAndRefreshCookie() throws Exception {
  given(authService.login(any(), any())).willReturn(authResult);
  given(refreshCookieFactory.create("refresh-token")).willReturn(ResponseCookie.from("refresh_token", "refresh-token").path("/api/auth").httpOnly(true).sameSite("Strict").build());

  mvc.perform(post("/api/auth/login")
      .contentType(MediaType.APPLICATION_JSON)
      .content("{\"email\":\"player@example.com\",\"password\":\"Password123!\"}"))
    .andExpect(status().isOk())
    .andExpect(header().stringValues(HttpHeaders.SET_COOKIE, Matchers.hasItem(Matchers.containsString("refresh_token=refresh-token"))))
    .andExpect(jsonPath("$.code").value("SUCCESS"))
    .andExpect(jsonPath("$.data.accessToken").value("access-token"));
}
```

- [ ] **Step 4：实现 `AuthService` 核心流程**

`AuthService` 必须提供这些 public 方法：

```java
AuthResult login(LoginRequest request, RequestMeta meta);
AuthResult register(RegisterRequest request, RequestMeta meta);
AuthResult refresh(String refreshToken, RequestMeta meta);
LogoutResponse logout(String accessToken);
AuthMeResponse getMe(String accessToken);
AuthenticatedSession authenticateAccessToken(String accessToken);
```

业务规则：

- `login` 先调用 `LoginLockoutService.assertNotLocked(email)`。
- 邮箱不存在、密码错误都抛 `AUTH_INVALID_CREDENTIALS`。
- 密码错误时调用 `recordFailedLogin(email)`。
- 登录成功调用 `clear(email)`。
- 非 `ACTIVE` 用户抛 `AUTH_USER_DISABLED`。
- `register` 先按 email 查重，存在则抛 `AUTH_EMAIL_REGISTERED`。
- `register` 创建 `"User"`、`"UserAuthProvider"`、`"PlayerProfile"` 三条记录，整个方法使用 `@Transactional`。
- `refresh` 只从 cookie 读取 refresh token，不读取 body。
- refresh 会轮换 access token 和 refresh token，并更新同一条 `"AuthSession"`。
- `logout` 根据 access token 找 session，将 status 更新为 `REVOKED`。
- `getMe` 根据 access token 找 session，更新 `lastActiveAt`，返回 `authenticated=true`。

- [ ] **Step 5：实现 controller**

`AuthController.java` 路由必须保持：

```java
@RestController
@RequestMapping("/api/auth")
public class AuthController {
  @PostMapping("/register")
  public ResponseEntity<ApiResponse<AuthResponse>> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest servletRequest) {}

  @PostMapping("/login")
  public ResponseEntity<ApiResponse<AuthResponse>> login(@Valid @RequestBody LoginRequest request, HttpServletRequest servletRequest) {}

  @PostMapping("/refresh")
  public ResponseEntity<ApiResponse<AuthResponse>> refresh(@CookieValue(name = "refresh_token", required = false) String refreshToken, HttpServletRequest servletRequest) {}

  @PostMapping("/logout")
  public ResponseEntity<ApiResponse<LogoutResponse>> logout(@RequestHeader(name = "Authorization", required = false) String authorization) {}

  @GetMapping("/me")
  public ApiResponse<AuthMeResponse> me(@RequestHeader(name = "Authorization", required = false) String authorization) {}
}
```

`Authorization` 解析规则：

```java
private String extractBearerToken(String authorization) {
  if (authorization == null || !authorization.startsWith("Bearer ")) {
    throw new BusinessException(ErrorCode.AUTH_TOKEN_MISSING);
  }
  return authorization.substring("Bearer ".length()).trim();
}
```

`refresh` 缺 cookie 时抛 `AUTH_REFRESH_TOKEN_INVALID`。

- [ ] **Step 6：运行认证接口测试**

执行：

```bash
mvn -f apps/server-java/pom.xml -Dtest=AuthControllerTest test
```

预期：全部通过。

- [ ] **Step 7：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/auth apps/server-java/src/test/java/com/intavern/auth/api
git commit -m "feat(java): migrate auth endpoints"
```

---

## Task 5：请求认证上下文和用户基础接口

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/common/security/*.java`
- 新增：`apps/server-java/src/main/java/com/intavern/user/api/UserController.java`
- 新增：`apps/server-java/src/main/java/com/intavern/user/api/dto/UpdateProfileRequest.java`
- 新增：`apps/server-java/src/main/java/com/intavern/user/api/vo/UserSavesResponse.java`
- 新增：`apps/server-java/src/main/java/com/intavern/user/service/UserService.java`
- 新增：`apps/server-java/src/test/java/com/intavern/user/api/UserControllerTest.java`

**接口：**

- 消费：`AuthService.authenticateAccessToken`、`AuthUserMapper`。
- 产出：`GET /api/users/me`、`PATCH /api/users/me`、`GET /api/users/:userId/saves`。

- [ ] **Step 1：实现当前用户上下文**

`CurrentUser.java`：

```java
package com.intavern.common.security;

import java.util.List;

public record CurrentUser(String userId, String email, String role, List<String> permissionCodes) {
  public boolean isAdmin() {
    return "ADMIN".equals(role) || "SUPER_ADMIN".equals(role) || permissionCodes.contains("admin.portal.access");
  }
}
```

`RequestUserContext.java`：

```java
package com.intavern.common.security;

import java.util.Optional;

public final class RequestUserContext {
  private static final ThreadLocal<CurrentUser> CURRENT = new ThreadLocal<>();

  private RequestUserContext() {}

  public static void set(CurrentUser user) {
    CURRENT.set(user);
  }

  public static Optional<CurrentUser> get() {
    return Optional.ofNullable(CURRENT.get());
  }

  public static CurrentUser require() {
    return get().orElseThrow(() -> new com.intavern.common.error.BusinessException(com.intavern.common.error.ErrorCode.AUTH_TOKEN_MISSING));
  }

  public static void clear() {
    CURRENT.remove();
  }
}
```

- [ ] **Step 2：实现认证拦截器**

`BearerAuthInterceptor` 放行路径：

- `/api/health`
- `/api/ready`
- `/api/auth/register`
- `/api/auth/login`
- `/api/auth/refresh`
- `/api/dev/bootstrap-user`
- `/v3/api-docs/**`
- `/swagger-ui/**`

其他 `/api/**` 请求读取 Bearer token，调用 `AuthService.authenticateAccessToken`，写入 `RequestUserContext`，请求结束后 clear。

- [ ] **Step 3：实现用户资料接口**

`UpdateProfileRequest.java`：

```java
package com.intavern.user.api.dto;

import jakarta.validation.constraints.Size;

public record UpdateProfileRequest(
    @Size(min = 2, max = 30) String nickname,
    @Size(min = 2, max = 30) String displayName,
    @Size(max = 32) String locale,
    @Size(max = 64) String timezone
) {}
```

`UserController.java` 路由：

```java
@RestController
@RequestMapping("/api/users")
public class UserController {
  @GetMapping("/me")
  public ApiResponse<PersistedUser> me() {}

  @PatchMapping("/me")
  public ApiResponse<PersistedUser> updateMe(@Valid @RequestBody UpdateProfileRequest request) {}

  @GetMapping("/{userId}/saves")
  public ApiResponse<UserSavesResponse> listSaves(@PathVariable String userId, @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int limit) {}
}
```

`listSaves` 规则：

- 当前用户 id 不等于 path userId 时抛 `USER_FORBIDDEN`。
- Phase 1 返回 `items=[]`、`total=0`、`page=<请求值>`、`limit=<请求值>`。
- Phase 2 接管后改为真实 `GameSession` 查询。

- [ ] **Step 4：写用户接口测试**

测试必须覆盖：

```java
@Test
void listSavesRejectsOtherUser() throws Exception {
  RequestUserContext.set(new CurrentUser("user-a", "a@example.com", "USER", List.of()));

  mvc.perform(get("/api/users/user-b/saves"))
    .andExpect(status().isForbidden())
    .andExpect(jsonPath("$.code").value("USER_FORBIDDEN"));
}
```

再覆盖同用户返回过渡空列表：

```java
@Test
void listSavesReturnsTransitionalEmptyListForSameUser() throws Exception {
  RequestUserContext.set(new CurrentUser("user-a", "a@example.com", "USER", List.of()));

  mvc.perform(get("/api/users/user-a/saves?page=2&limit=10"))
    .andExpect(status().isOk())
    .andExpect(jsonPath("$.data.items").isArray())
    .andExpect(jsonPath("$.data.total").value(0))
    .andExpect(jsonPath("$.data.page").value(2))
    .andExpect(jsonPath("$.data.limit").value(10));
}
```

- [ ] **Step 5：运行用户接口测试**

执行：

```bash
mvn -f apps/server-java/pom.xml -Dtest=UserControllerTest test
```

预期：全部通过。

- [ ] **Step 6：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/common/security apps/server-java/src/main/java/com/intavern/user apps/server-java/src/test/java/com/intavern/user
git commit -m "feat(java): add authenticated user endpoints"
```

---

## Task 6：本地开发用户兜底接口

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/dev/DevBootstrapController.java`
- 新增：`apps/server-java/src/test/java/com/intavern/dev/DevBootstrapControllerTest.java`

**接口：**

- 消费：`AuthUserMapper`、`EntityIdGenerator`、`AppProperties.devUser()`。
- 产出：local/dev/test profile 下可用的 `POST /api/dev/bootstrap-user`。

- [ ] **Step 1：写 profile 限制测试**

测试必须覆盖：

```java
@Test
void devBootstrapControllerIsNotLoadedInProdProfile() {
  new ApplicationContextRunner()
      .withPropertyValues("spring.profiles.active=prod")
      .withUserConfiguration(DevBootstrapController.class)
      .run(context -> assertThat(context).doesNotHaveBean(DevBootstrapController.class));
}
```

- [ ] **Step 2：实现控制器**

`DevBootstrapController` 必须：

- 使用 `@Profile({"local", "dev", "test"})`。
- 路由为 `POST /api/dev/bootstrap-user`。
- 默认 email 为 `local-player@intavern.local`。
- 默认 displayName 为 `Local Player`。
- 已存在则返回现有用户。
- 不存在则创建 `"User"` 和 `"PlayerProfile"`。
- 不创建登录 session。
- 返回 `PersistedUser`，字段与 NestJS dev endpoint 保持：`userId`、`email`、`nickname`、`profile.displayName`。

- [ ] **Step 3：运行测试**

执行：

```bash
mvn -f apps/server-java/pom.xml -Dtest=DevBootstrapControllerTest test
```

预期：全部通过。

- [ ] **Step 4：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/dev apps/server-java/src/test/java/com/intavern/dev
git commit -m "feat(java): add local dev bootstrap user"
```

---

## Task 7：前端统一响应 envelope 兼容

**文件：**

- 修改：`src/services/apiClient.ts`
- 修改：`src/services/authClient.ts`
- 修改：`src/services/sessionPersistence.ts`
- 新增：`src/services/__tests__/apiClient.envelope.test.ts`
- 新增：`src/services/__tests__/authClient.refresh.test.ts`

**接口：**

- 消费：Java `ApiResponse<T>`：`{ code, message, data, traceId, timestamp }`。
- 产出：前端业务代码继续拿到 `AuthResponse`、`AuthMeResponse`、`PersistedUser` 原始 data。

- [ ] **Step 1：写 apiClient envelope 测试**

测试必须覆盖：

```ts
it('unwraps Java ApiResponse envelope', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(JSON.stringify({
    code: 'SUCCESS',
    message: 'OK',
    data: { accessToken: 'token' },
    traceId: 'trace-1',
    timestamp: '2026-07-08T00:00:00Z'
  }), { status: 200, headers: { 'Content-Type': 'application/json' } })));

  await expect(apiRequest<{ accessToken: string }>('/api/auth/login', { method: 'POST' }))
    .resolves.toEqual({ accessToken: 'token' });
});
```

再覆盖 Java 错误 envelope：

```ts
it('preserves backend error code from Java envelope', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(JSON.stringify({
    code: 'AUTH_INVALID_CREDENTIALS',
    message: '邮箱或密码错误',
    data: null,
    traceId: 'trace-2',
    timestamp: '2026-07-08T00:00:00Z'
  }), { status: 401, headers: { 'Content-Type': 'application/json' } })));

  await expect(apiRequest('/api/auth/login', { method: 'POST', skipAuth: true }))
    .rejects.toMatchObject({ code: 'AUTH_INVALID_CREDENTIALS', status: 401, traceId: 'trace-2' });
});
```

- [ ] **Step 2：实现 envelope 判断和解包**

在 `apiClient.ts` 增加：

```ts
interface ApiEnvelope<T> {
  code: string;
  message: string;
  data: T;
  traceId?: string;
  timestamp?: string;
}

function isApiEnvelope(value: unknown): value is ApiEnvelope<unknown> {
  return Boolean(
    value &&
    typeof value === 'object' &&
    'code' in value &&
    'message' in value &&
    'data' in value
  );
}

export function unwrapApiResponse<T>(body: unknown, status: number, fallbackTraceId: string): T {
  if (isApiEnvelope(body)) {
    if (body.code !== 'SUCCESS') {
      throw new ApiError({
        code: body.code,
        message: body.message,
        status,
        details: body,
        traceId: body.traceId ?? fallbackTraceId,
      });
    }
    return body.data as T;
  }
  return body as T;
}
```

成功响应处改为：

```ts
const body = await response.json();
return unwrapApiResponse<T>(body, response.status, traceId);
```

错误响应解析处保留 Java code：

```ts
async function parseErrorBody(response: Response): Promise<{ code?: string; details?: unknown; message?: string; traceId?: string }> {
  try {
    const body = await response.json();
    if (body && typeof body === 'object') {
      const record = body as Record<string, unknown>;
      return {
        code: typeof record.code === 'string' ? record.code : undefined,
        details: body,
        message: typeof record.message === 'string' ? record.message : undefined,
        traceId: typeof record.traceId === 'string' ? record.traceId : undefined,
      };
    }
  } catch {
  }
  return {};
}
```

抛错处的 code 必须从 `parseErrorBody` 读取：

```ts
throw new ApiError({
  code: code ?? 'HTTP_ERROR',
  message: errorMessage,
  status: response.status,
  details,
  traceId: backendTraceId ?? traceId,
});
```

- [ ] **Step 3：修改 refresh 直连 fetch**

`authClient.ts` 的 `attemptTokenRefresh()` 中：

```ts
const raw = await res.json();
const data = unwrapApiResponse<AuthResponse>(raw, res.status, crypto.randomUUID());
persistAuthTokens(data.accessToken);
return true;
```

`authClient.ts` import 增加：

```ts
unwrapApiResponse
```

- [ ] **Step 4：修改 dev bootstrap 调用**

`sessionPersistence.ts`：

```ts
export async function bootstrapLocalUser() {
  return apiRequest<PersistedUser>('/api/dev/bootstrap-user', {
    method: 'POST',
    skipAuth: true
  });
}
```

- [ ] **Step 5：运行前端测试和类型检查**

执行：

```bash
npm test -- --run src/services/__tests__/apiClient.envelope.test.ts src/services/__tests__/authClient.refresh.test.ts
npm run typecheck
```

预期：测试通过，TypeScript 无错误。

- [ ] **Step 6：提交**

```bash
git add src/services/apiClient.ts src/services/authClient.ts src/services/sessionPersistence.ts src/services/__tests__/apiClient.envelope.test.ts src/services/__tests__/authClient.refresh.test.ts
git commit -m "fix(frontend): support Java API response envelope"
```

---

## Task 8：Phase 1 集成验收

**文件：**

- 修改：无新增业务文件。

**接口：**

- 消费：Task 1-7 全部产物。
- 产出：Java auth/user 可本地运行，前端可登录、刷新、查询当前用户。

- [ ] **Step 1：编译 Java 后台**

执行：

```bash
mvn -f apps/server-java/pom.xml test
```

预期：全部 Java 测试通过。

- [ ] **Step 2：启动基础依赖并同步数据库 schema**

执行：

```bash
docker compose -f infra/docker-compose.yml up -d postgres redis minio create-bucket
bash scripts/db-migrate-java.sh config/local-stack.env
```

预期：PostgreSQL、Redis、MinIO healthy，数据库包含 `"AuthSession"."accessTokenExpiresAt"`。

- [ ] **Step 3：启动 Java 后台**

执行：

```bash
SPRING_PROFILES_ACTIVE=local mvn -f apps/server-java/pom.xml spring-boot:run
```

预期：服务监听 `http://127.0.0.1:3000`，`GET /api/health` 返回 `SUCCESS`。

- [ ] **Step 4：注册用户**

执行：

```bash
curl -i -sS http://127.0.0.1:3000/api/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"email":"phase1-player@example.com","password":"Password123!","nickname":"Phase One Player"}'
```

预期：

- HTTP 200。
- 响应 JSON `code=SUCCESS`。
- `data.accessToken` 存在。
- 响应 header 包含 `Set-Cookie: refresh_token=...; Path=/api/auth; HttpOnly; SameSite=Strict`。

- [ ] **Step 5：登录用户**

执行：

```bash
curl -i -sS http://127.0.0.1:3000/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"phase1-player@example.com","password":"Password123!"}'
```

预期：HTTP 200，返回新的 `data.accessToken` 和 refresh cookie。

- [ ] **Step 6：查询当前用户**

把 Step 5 的 access token 写入变量后执行：

```bash
curl -sS http://127.0.0.1:3000/api/auth/me \
  -H "Authorization: Bearer $ACCESS_TOKEN"
```

预期：

- `code=SUCCESS`。
- `data.authenticated=true`。
- `data.user.email=phase1-player@example.com`。

- [ ] **Step 7：验证 refresh cookie**

把 Step 5 的 cookie 保存到文件后执行：

```bash
curl -i -sS http://127.0.0.1:3000/api/auth/refresh \
  -X POST \
  -b /tmp/intavern-refresh-cookie.txt \
  -c /tmp/intavern-refresh-cookie.txt
```

预期：HTTP 200，返回新的 `data.accessToken`，并重新设置 `refresh_token` cookie。

- [ ] **Step 8：验证登出**

执行：

```bash
curl -i -sS http://127.0.0.1:3000/api/auth/logout \
  -X POST \
  -H "Authorization: Bearer $ACCESS_TOKEN"
```

预期：HTTP 200，响应 `data.ok=true`，并清理 refresh cookie。

- [ ] **Step 9：验证前端构建**

执行：

```bash
npm run build
```

预期：构建通过。

- [ ] **Step 10：提交验收记录**

如果只修改测试或文档记录：

```bash
git status --short
git commit --allow-empty -m "test(java): verify auth phase one"
```

---

## 自查结果

- 设计覆盖：本计划覆盖 Phase 1 的认证接口、用户基础接口、本地开发兜底用户、Redis 登录锁定、密码兼容、token/cookie 兼容、前端 Java envelope 兼容。
- 暂缓内容：真实 `/api/users/:userId/saves` 数据查询放到 Phase 2 会话迁移；头像上传放到上传模块迁移；用户用量放到配额模块迁移；审计日志写入放到审计模块迁移。
- 类型一致性：Java 响应字段与 `src/types/index.ts` 的 `AuthResponse`、`AuthMeResponse`、`PersistedUser`、`UserCapabilities` 保持一致。
- 数据库一致性：所有 PostgreSQL PascalCase 表名和 camelCase 字段在 MyBatis XML 中显式双引号。
- 兼容性：NestJS 直出响应和 Java `ApiResponse<T>` envelope 都被前端支持。

---

## 执行交接

Plan complete and saved to `docs/superpowers/plans/2026-07-08-java-backend-phase1-auth-user.md`. Two execution options:

**1. Subagent-Driven（推荐）** - 每个 task 派发一个新 subagent，我在 task 之间 review，适合这种迁移量较大的工作。

**2. Inline Execution** - 在当前会话里使用 `superpowers:executing-plans` 执行，按 task 批量推进并设置检查点。

建议先执行 Phase 0，再执行本 Phase 1。

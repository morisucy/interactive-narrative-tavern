# Java 后台 Phase 0 基础骨架实施计划

> **给 agentic worker 的要求：** 实施本计划时必须使用 `superpowers:subagent-driven-development`（推荐）或 `superpowers:executing-plans`。所有步骤使用 checkbox（`- [ ]`）追踪。

**目标：** 在 `apps/server-java` 下建立第一版可独立验收的 Java 后台基础骨架，包含 Spring Boot 启动、统一响应和异常契约、健康检查、类型化配置、本地栈运行时切换。

**架构：** 本计划只覆盖已批准 Java 迁移设计中的 Phase 0。它会在现有 NestJS 服务旁边创建一个 Spring Boot 模块化单体，保留 NestJS 作为参考实现，并让本地部署脚本一次只选择一个 active API runtime。

**技术栈：** Java 21、Spring Boot 3、Maven、PostgreSQL、Redis、MinIO、springdoc-openapi、Docker Compose、现有 shell 脚本。

## 全局约束

- 后端运行时：Java 21。
- 应用框架：Spring Boot 3。
- 构建工具：Maven。
- 后续持久层目标：MyBatis Plus。
- 后续认证目标：Sa-Token。
- 数据库：第一轮迁移保留 PostgreSQL。
- 缓存：Redis。
- 对象存储：MinIO。
- API 文档：springdoc-openapi。
- 部署方式：保留现有 Docker Compose 和一键本地部署形态。
- 不删除、不重写 `apps/api`；迁移期间 NestJS 继续作为参考后台。
- Java 服务 Phase 0 不暴露 `/api/dev/bootstrap-user`。
- Phase 0 必须保留 `/api/health` 和 `/api/ready`。
- 如果 `.kiro/` 作为无关未跟踪目录存在，不要触碰它。

---

## 范围检查

已批准的设计文档覆盖认证、用户、会话、LLM、配额、世界模板、上传、审计、运维和最终切流。这个范围太大，不能写成一份可执行计划。

本计划只覆盖 Phase 0：Java 基础骨架和本地栈集成。Phase 0 验证完成后，再单独编写 Phase 1 认证和用户迁移计划。

## 文件结构

新增：

- `apps/server-java/pom.xml`：Maven 项目和依赖。
- `apps/server-java/Dockerfile`：Java 服务容器构建。
- `apps/server-java/src/main/java/com/intavern/TavernServerApplication.java`：Spring Boot 入口。
- `apps/server-java/src/main/java/com/intavern/common/api/ApiResponse.java`：统一响应封装。
- `apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java`：Phase 0 错误码。
- `apps/server-java/src/main/java/com/intavern/common/error/BusinessException.java`：业务异常类型。
- `apps/server-java/src/main/java/com/intavern/common/error/GlobalExceptionHandler.java`：异常到响应封装的转换。
- `apps/server-java/src/main/java/com/intavern/common/web/TraceIdFilter.java`：请求 traceId 传递。
- `apps/server-java/src/main/java/com/intavern/config/AppProperties.java`：类型化应用配置。
- `apps/server-java/src/main/java/com/intavern/config/MinioConfig.java`：MinIO client 配置。
- `apps/server-java/src/main/java/com/intavern/config/OpenApiConfig.java`：OpenAPI 元数据。
- `apps/server-java/src/main/java/com/intavern/health/DependencyHealthService.java`：依赖探测。
- `apps/server-java/src/main/java/com/intavern/health/HealthController.java`：`/api/health` 和 `/api/ready`。
- `apps/server-java/src/main/resources/application.yml`：从环境变量映射的 Spring 配置。
- `apps/server-java/src/test/java/com/intavern/TavernServerApplicationTests.java`：上下文测试。
- `apps/server-java/src/test/java/com/intavern/common/error/GlobalExceptionHandlerTest.java`：错误响应契约测试。
- `apps/server-java/src/test/java/com/intavern/health/HealthControllerTest.java`：健康检查响应测试。

修改：

- `.gitignore`：忽略 `apps/server-java/.env`。
- `config/local-stack.env.example`：增加 `API_RUNTIME=nestjs`。
- `scripts/render-stack-config.sh`：渲染 `apps/server-java/.env`。
- `scripts/stack-deploy.sh`：支持 `API_RUNTIME=nestjs|java`。

## Task 1：创建 Spring Boot 应用骨架

**文件：**

- 新增：`apps/server-java/pom.xml`
- 新增：`apps/server-java/src/main/java/com/intavern/TavernServerApplication.java`
- 新增：`apps/server-java/src/main/resources/application.yml`
- 新增：`apps/server-java/src/test/java/com/intavern/TavernServerApplicationTests.java`

**接口：**

- 消费：无已有 Java 代码。
- 产出：`com.intavern.TavernServerApplication`，供后续所有 Java 任务使用。

- [ ] **Step 1：先写失败的上下文测试**

创建 `apps/server-java/src/test/java/com/intavern/TavernServerApplicationTests.java`：

```java
package com.intavern;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class TavernServerApplicationTests {

  @Test
  void contextLoads() {
  }
}
```

- [ ] **Step 2：运行测试，确认骨架不存在时失败**

执行：

```bash
mvn -f apps/server-java/pom.xml test
```

预期：失败，原因是 `apps/server-java/pom.xml` 还不存在。

- [ ] **Step 3：创建 Maven 项目**

创建 `apps/server-java/pom.xml`：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
  <modelVersion>4.0.0</modelVersion>

  <parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>3.3.5</version>
    <relativePath/>
  </parent>

  <groupId>com.intavern</groupId>
  <artifactId>interactive-narrative-tavern-server</artifactId>
  <version>0.1.0</version>
  <name>Interactive Narrative Tavern Java Server</name>
  <description>Java backend for Interactive Narrative Tavern</description>

  <properties>
    <java.version>21</java.version>
    <springdoc.version>2.6.0</springdoc.version>
  </properties>

  <dependencies>
    <dependency>
      <groupId>org.springframework.boot</groupId>
      <artifactId>spring-boot-starter-web</artifactId>
    </dependency>
    <dependency>
      <groupId>org.springframework.boot</groupId>
      <artifactId>spring-boot-starter-validation</artifactId>
    </dependency>
    <dependency>
      <groupId>org.springdoc</groupId>
      <artifactId>springdoc-openapi-starter-webmvc-ui</artifactId>
      <version>${springdoc.version}</version>
    </dependency>
    <dependency>
      <groupId>org.springframework.boot</groupId>
      <artifactId>spring-boot-starter-test</artifactId>
      <scope>test</scope>
    </dependency>
  </dependencies>

  <build>
    <finalName>interactive-narrative-tavern-server</finalName>
    <plugins>
      <plugin>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-maven-plugin</artifactId>
      </plugin>
    </plugins>
  </build>
</project>
```

- [ ] **Step 4：创建应用入口**

创建 `apps/server-java/src/main/java/com/intavern/TavernServerApplication.java`：

```java
package com.intavern;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class TavernServerApplication {

  public static void main(String[] args) {
    SpringApplication.run(TavernServerApplication.class, args);
  }
}
```

- [ ] **Step 5：创建基础应用配置**

创建 `apps/server-java/src/main/resources/application.yml`：

```yaml
server:
  port: ${SERVER_PORT:3000}

spring:
  application:
    name: interactive-narrative-tavern-server
  profiles:
    active: ${SPRING_PROFILES_ACTIVE:local}

intavern:
  frontend-url: ${FRONTEND_URL:http://localhost:5173}
```

- [ ] **Step 6：运行上下文测试**

执行：

```bash
mvn -f apps/server-java/pom.xml test
```

预期：通过，并输出 `BUILD SUCCESS`。

- [ ] **Step 7：提交**

```bash
git add apps/server-java/pom.xml apps/server-java/src/main/java/com/intavern/TavernServerApplication.java apps/server-java/src/main/resources/application.yml apps/server-java/src/test/java/com/intavern/TavernServerApplicationTests.java
git commit -m "feat: scaffold Java backend app"
```

## Task 2：加入 API 契约、traceId 和异常处理

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/common/api/ApiResponse.java`
- 新增：`apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java`
- 新增：`apps/server-java/src/main/java/com/intavern/common/error/BusinessException.java`
- 新增：`apps/server-java/src/main/java/com/intavern/common/error/GlobalExceptionHandler.java`
- 新增：`apps/server-java/src/main/java/com/intavern/common/web/TraceIdFilter.java`
- 新增：`apps/server-java/src/test/java/com/intavern/common/error/GlobalExceptionHandlerTest.java`

**接口：**

- 消费：`TavernServerApplication`。
- 产出：
  - `ApiResponse.ok(T data)`
  - `ApiResponse.ok(T data, String traceId)`
  - `ApiResponse.failure(String code, String message, String traceId)`
  - `BusinessException(ErrorCode errorCode)`
  - 响应头 `X-Trace-Id`

- [ ] **Step 1：先写失败的错误响应契约测试**

创建 `apps/server-java/src/test/java/com/intavern/common/error/GlobalExceptionHandlerTest.java`：

```java
package com.intavern.common.error;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(GlobalExceptionHandlerTest.ProbeController.class)
@Import({GlobalExceptionHandler.class, com.intavern.common.web.TraceIdFilter.class})
class GlobalExceptionHandlerTest {

  private final MockMvc mockMvc;

  GlobalExceptionHandlerTest(MockMvc mockMvc) {
    this.mockMvc = mockMvc;
  }

  @Test
  void mapsBusinessExceptionToStableEnvelope() throws Exception {
    mockMvc.perform(get("/probe/business-error").header("X-Trace-Id", "trace-from-test"))
      .andExpect(status().isBadRequest())
      .andExpect(header().string("X-Trace-Id", "trace-from-test"))
      .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
      .andExpect(jsonPath("$.message").value("请求参数不合法"))
      .andExpect(jsonPath("$.data").doesNotExist())
      .andExpect(jsonPath("$.traceId").value("trace-from-test"))
      .andExpect(jsonPath("$.timestamp").isNumber());
  }

  @RestController
  static class ProbeController {
    @GetMapping("/probe/business-error")
    void businessError() {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
  }
}
```

- [ ] **Step 2：运行测试，确认缺少契约代码时失败**

执行：

```bash
mvn -f apps/server-java/pom.xml -Dtest=GlobalExceptionHandlerTest test
```

预期：失败，原因是 `ApiResponse`、`ErrorCode`、`BusinessException`、`GlobalExceptionHandler` 和 `TraceIdFilter` 尚不存在。

- [ ] **Step 3：创建响应封装**

创建 `apps/server-java/src/main/java/com/intavern/common/api/ApiResponse.java`：

```java
package com.intavern.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(
  String code,
  String message,
  T data,
  String traceId,
  long timestamp
) {
  public static <T> ApiResponse<T> ok(T data) {
    return ok(data, null);
  }

  public static <T> ApiResponse<T> ok(T data, String traceId) {
    return new ApiResponse<>("SUCCESS", "success", data, traceId, Instant.now().toEpochMilli());
  }

  public static ApiResponse<Void> failure(String code, String message, String traceId) {
    return new ApiResponse<>(code, message, null, traceId, Instant.now().toEpochMilli());
  }
}
```

- [ ] **Step 4：创建错误码和业务异常类型**

创建 `apps/server-java/src/main/java/com/intavern/common/error/ErrorCode.java`：

```java
package com.intavern.common.error;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
  VALIDATION_FAILED("请求参数不合法", HttpStatus.BAD_REQUEST),
  SYSTEM_INTERNAL_ERROR("系统内部错误", HttpStatus.INTERNAL_SERVER_ERROR);

  private final String message;
  private final HttpStatus status;

  ErrorCode(String message, HttpStatus status) {
    this.message = message;
    this.status = status;
  }

  public String message() {
    return message;
  }

  public HttpStatus status() {
    return status;
  }
}
```

创建 `apps/server-java/src/main/java/com/intavern/common/error/BusinessException.java`：

```java
package com.intavern.common.error;

public class BusinessException extends RuntimeException {

  private final ErrorCode errorCode;

  public BusinessException(ErrorCode errorCode) {
    super(errorCode.message());
    this.errorCode = errorCode;
  }

  public ErrorCode errorCode() {
    return errorCode;
  }
}
```

- [ ] **Step 5：创建 trace filter 和异常处理器**

创建 `apps/server-java/src/main/java/com/intavern/common/web/TraceIdFilter.java`：

```java
package com.intavern.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class TraceIdFilter extends OncePerRequestFilter {

  public static final String TRACE_HEADER = "X-Trace-Id";
  public static final String MDC_KEY = "traceId";

  @Override
  protected void doFilterInternal(
    HttpServletRequest request,
    HttpServletResponse response,
    FilterChain filterChain
  ) throws ServletException, IOException {
    String traceId = request.getHeader(TRACE_HEADER);
    if (traceId == null || traceId.isBlank()) {
      traceId = UUID.randomUUID().toString();
    }
    response.setHeader(TRACE_HEADER, traceId);
    MDC.put(MDC_KEY, traceId);
    request.setAttribute(MDC_KEY, traceId);
    try {
      filterChain.doFilter(request, response);
    } finally {
      MDC.remove(MDC_KEY);
    }
  }
}
```

创建 `apps/server-java/src/main/java/com/intavern/common/error/GlobalExceptionHandler.java`：

```java
package com.intavern.common.error;

import com.intavern.common.api.ApiResponse;
import com.intavern.common.web.TraceIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

  @ExceptionHandler(BusinessException.class)
  public ResponseEntity<ApiResponse<Void>> handleBusinessException(
    BusinessException exception,
    HttpServletRequest request
  ) {
    ErrorCode code = exception.errorCode();
    return ResponseEntity
      .status(code.status())
      .body(ApiResponse.failure(code.name(), code.message(), traceId(request)));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ApiResponse<Void>> handleValidationException(
    MethodArgumentNotValidException exception,
    HttpServletRequest request
  ) {
    ErrorCode code = ErrorCode.VALIDATION_FAILED;
    return ResponseEntity
      .status(code.status())
      .body(ApiResponse.failure(code.name(), code.message(), traceId(request)));
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ApiResponse<Void>> handleUnexpectedException(
    Exception exception,
    HttpServletRequest request
  ) {
    ErrorCode code = ErrorCode.SYSTEM_INTERNAL_ERROR;
    return ResponseEntity
      .status(code.status())
      .body(ApiResponse.failure(code.name(), code.message(), traceId(request)));
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }
}
```

- [ ] **Step 6：运行错误契约测试**

执行：

```bash
mvn -f apps/server-java/pom.xml -Dtest=GlobalExceptionHandlerTest test
```

预期：通过。

- [ ] **Step 7：提交**

```bash
git add apps/server-java/src/main/java/com/intavern/common apps/server-java/src/test/java/com/intavern/common
git commit -m "feat: add Java API error contract"
```

## Task 3：加入类型化配置和健康检查接口

**文件：**

- 修改：`apps/server-java/pom.xml`
- 修改：`apps/server-java/src/main/resources/application.yml`
- 修改：`apps/server-java/src/test/java/com/intavern/TavernServerApplicationTests.java`
- 新增：`apps/server-java/src/main/java/com/intavern/config/AppProperties.java`
- 新增：`apps/server-java/src/main/java/com/intavern/config/MinioConfig.java`
- 新增：`apps/server-java/src/main/java/com/intavern/health/DependencyHealthService.java`
- 新增：`apps/server-java/src/main/java/com/intavern/health/HealthController.java`
- 新增：`apps/server-java/src/test/java/com/intavern/health/HealthControllerTest.java`

**接口：**

- 消费：
  - `ApiResponse.ok(T data, String traceId)`
  - `TraceIdFilter.MDC_KEY`
- 产出：
  - `GET /api/health`
  - `GET /api/ready`
  - `DependencyHealthService.health()`
  - `DependencyHealthService.ready()`

- [ ] **Step 1：先写失败的健康检查测试**

创建 `apps/server-java/src/test/java/com/intavern/health/HealthControllerTest.java`：

```java
package com.intavern.health;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.intavern.common.error.GlobalExceptionHandler;
import com.intavern.common.web.TraceIdFilter;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(HealthController.class)
@Import({TraceIdFilter.class, GlobalExceptionHandler.class})
class HealthControllerTest {

  private final MockMvc mockMvc;

  @MockBean
  private DependencyHealthService dependencyHealthService;

  HealthControllerTest(MockMvc mockMvc) {
    this.mockMvc = mockMvc;
  }

  @Test
  void healthReturnsEnvelope() throws Exception {
    when(dependencyHealthService.health()).thenReturn(Map.of(
      "status", "ok",
      "service", "interactive-narrative-tavern-java-api"
    ));

    mockMvc.perform(get("/api/health").header("X-Trace-Id", "health-trace"))
      .andExpect(status().isOk())
      .andExpect(header().string("X-Trace-Id", "health-trace"))
      .andExpect(jsonPath("$.code").value("SUCCESS"))
      .andExpect(jsonPath("$.data.status").value("ok"))
      .andExpect(jsonPath("$.data.service").value("interactive-narrative-tavern-java-api"))
      .andExpect(jsonPath("$.traceId").value("health-trace"));
  }

  @Test
  void readyReturnsDependencyMap() throws Exception {
    when(dependencyHealthService.ready()).thenReturn(Map.of(
      "status", "ready",
      "database", "connected",
      "redis", "connected",
      "minio", "connected"
    ));

    mockMvc.perform(get("/api/ready").header("X-Trace-Id", "ready-trace"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.code").value("SUCCESS"))
      .andExpect(jsonPath("$.data.status").value("ready"))
      .andExpect(jsonPath("$.data.database").value("connected"))
      .andExpect(jsonPath("$.data.redis").value("connected"))
      .andExpect(jsonPath("$.data.minio").value("connected"))
      .andExpect(jsonPath("$.traceId").value("ready-trace"));
  }
}
```

- [ ] **Step 2：运行健康检查测试，确认接口不存在时失败**

执行：

```bash
mvn -f apps/server-java/pom.xml -Dtest=HealthControllerTest test
```

预期：失败，原因是 `HealthController` 和 `DependencyHealthService` 不存在。

- [ ] **Step 3：在 Maven 中加入依赖客户端**

修改 `apps/server-java/pom.xml`，在 `<dependencies>` 中加入：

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
      <groupId>org.postgresql</groupId>
      <artifactId>postgresql</artifactId>
      <scope>runtime</scope>
    </dependency>
    <dependency>
      <groupId>io.minio</groupId>
      <artifactId>minio</artifactId>
      <version>8.5.12</version>
    </dependency>
    <dependency>
      <groupId>com.h2database</groupId>
      <artifactId>h2</artifactId>
      <scope>test</scope>
    </dependency>
```

- [ ] **Step 4：扩展应用配置**

修改 `apps/server-java/src/main/resources/application.yml`：

```yaml
server:
  port: ${SERVER_PORT:3000}

spring:
  application:
    name: interactive-narrative-tavern-server
  profiles:
    active: ${SPRING_PROFILES_ACTIVE:local}
  datasource:
    url: ${SPRING_DATASOURCE_URL:jdbc:postgresql://127.0.0.1:5432/intavern}
    username: ${SPRING_DATASOURCE_USERNAME:intavern}
    password: ${SPRING_DATASOURCE_PASSWORD:intavern_local_dev}
    driver-class-name: org.postgresql.Driver
  data:
    redis:
      url: ${SPRING_DATA_REDIS_URL:redis://127.0.0.1:6379}

intavern:
  frontend-url: ${FRONTEND_URL:http://localhost:5173}
  minio:
    endpoint: ${S3_ENDPOINT:http://127.0.0.1:9000}
    access-key: ${S3_ACCESS_KEY:minioadmin}
    secret-key: ${S3_SECRET_KEY:minioadmin123}
    bucket: ${S3_BUCKET:interactive-narrative-tavern}
```

- [ ] **Step 5：创建类型化配置**

创建 `apps/server-java/src/main/java/com/intavern/config/AppProperties.java`：

```java
package com.intavern.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "intavern")
public record AppProperties(
  @NotBlank String frontendUrl,
  @Valid MinioProperties minio
) {
  public record MinioProperties(
    @NotBlank String endpoint,
    @NotBlank String accessKey,
    @NotBlank String secretKey,
    @NotBlank String bucket
  ) {
  }
}
```

修改 `apps/server-java/src/main/java/com/intavern/TavernServerApplication.java`：

```java
package com.intavern;

import com.intavern.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
public class TavernServerApplication {

  public static void main(String[] args) {
    SpringApplication.run(TavernServerApplication.class, args);
  }
}
```

- [ ] **Step 6：创建依赖健康检查 service 和 controller**

创建 `apps/server-java/src/main/java/com/intavern/health/DependencyHealthService.java`：

```java
package com.intavern.health;

import com.intavern.config.AppProperties;
import io.minio.BucketExistsArgs;
import io.minio.MinioClient;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class DependencyHealthService {

  private final JdbcTemplate jdbcTemplate;
  private final StringRedisTemplate stringRedisTemplate;
  private final MinioClient minioClient;
  private final AppProperties appProperties;

  public DependencyHealthService(
    JdbcTemplate jdbcTemplate,
    StringRedisTemplate stringRedisTemplate,
    MinioClient minioClient,
    AppProperties appProperties
  ) {
    this.jdbcTemplate = jdbcTemplate;
    this.stringRedisTemplate = stringRedisTemplate;
    this.minioClient = minioClient;
    this.appProperties = appProperties;
  }

  public Map<String, Object> health() {
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("status", "ok");
    result.put("service", "interactive-narrative-tavern-java-api");
    result.put("database", checkDatabase());
    return result;
  }

  public Map<String, Object> ready() {
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("status", "ready");
    result.put("database", checkDatabase());
    result.put("redis", checkRedis());
    result.put("minio", checkMinio());
    return result;
  }

  private String checkDatabase() {
    Integer value = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
    return Integer.valueOf(1).equals(value) ? "connected" : "unhealthy";
  }

  private String checkRedis() {
    try (RedisConnection connection = stringRedisTemplate.getConnectionFactory().getConnection()) {
      String pong = connection.ping();
      return "PONG".equalsIgnoreCase(pong) ? "connected" : "unhealthy";
    } catch (Exception exception) {
      return "unhealthy";
    }
  }

  private String checkMinio() {
    try {
      boolean exists = minioClient.bucketExists(
        BucketExistsArgs.builder().bucket(appProperties.minio().bucket()).build()
      );
      return exists ? "connected" : "bucket_missing";
    } catch (Exception exception) {
      return "unhealthy";
    }
  }
}
```

创建 `apps/server-java/src/main/java/com/intavern/health/HealthController.java`：

```java
package com.intavern.health;

import com.intavern.common.api.ApiResponse;
import com.intavern.common.web.TraceIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {

  private final DependencyHealthService dependencyHealthService;

  public HealthController(DependencyHealthService dependencyHealthService) {
    this.dependencyHealthService = dependencyHealthService;
  }

  @GetMapping("/api/health")
  public ApiResponse<Map<String, Object>> health(HttpServletRequest request) {
    return ApiResponse.ok(dependencyHealthService.health(), traceId(request));
  }

  @GetMapping("/api/ready")
  public ApiResponse<Map<String, Object>> ready(HttpServletRequest request) {
    return ApiResponse.ok(dependencyHealthService.ready(), traceId(request));
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }
}
```

- [ ] **Step 7：让上下文测试不依赖本地 PostgreSQL**

修改 `apps/server-java/src/test/java/com/intavern/TavernServerApplicationTests.java`：

```java
package com.intavern;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
  "spring.datasource.url=jdbc:h2:mem:intavern;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
  "spring.datasource.driver-class-name=org.h2.Driver",
  "spring.datasource.username=sa",
  "spring.datasource.password=",
  "spring.data.redis.url=redis://127.0.0.1:6379",
  "intavern.minio.endpoint=http://127.0.0.1:9000",
  "intavern.minio.access-key=minioadmin",
  "intavern.minio.secret-key=minioadmin123",
  "intavern.minio.bucket=interactive-narrative-tavern"
})
class TavernServerApplicationTests {

  @Test
  void contextLoads() {
  }
}
```

- [ ] **Step 8：创建 MinIO client 配置**

创建 `apps/server-java/src/main/java/com/intavern/config/MinioConfig.java`：

```java
package com.intavern.config;

import io.minio.MinioClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MinioConfig {

  @Bean
  MinioClient minioClient(AppProperties properties) {
    return MinioClient.builder()
      .endpoint(properties.minio().endpoint())
      .credentials(properties.minio().accessKey(), properties.minio().secretKey())
      .build();
  }
}
```

- [ ] **Step 9：运行健康检查测试**

执行：

```bash
mvn -f apps/server-java/pom.xml -Dtest=HealthControllerTest test
```

预期：通过。

- [ ] **Step 10：运行全部 Java 测试**

执行：

```bash
mvn -f apps/server-java/pom.xml test
```

预期：通过。

- [ ] **Step 11：提交**

```bash
git add apps/server-java/pom.xml apps/server-java/src/main/java/com/intavern apps/server-java/src/main/resources/application.yml apps/server-java/src/test/java/com/intavern
git commit -m "feat: add Java health foundation"
```

## Task 4：加入 OpenAPI、Dockerfile 和本地配置渲染

**文件：**

- 新增：`apps/server-java/src/main/java/com/intavern/config/OpenApiConfig.java`
- 新增：`apps/server-java/Dockerfile`
- 修改：`.gitignore`
- 修改：`config/local-stack.env.example`
- 修改：`scripts/render-stack-config.sh`

**接口：**

- 消费：
  - Task 1 创建的 `apps/server-java` Maven 项目。
  - Task 3 创建的 `AppProperties`。
- 产出：
  - `apps/server-java/.env`
  - `.runtime/stack.meta.env` 中的 `API_RUNTIME` 元数据
  - Java Docker 镜像构建上下文

- [ ] **Step 1：添加 OpenAPI 配置**

创建 `apps/server-java/src/main/java/com/intavern/config/OpenApiConfig.java`：

```java
package com.intavern.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

  @Bean
  OpenAPI intavernOpenApi() {
    return new OpenAPI()
      .info(new Info()
        .title("Interactive Narrative Tavern Java API")
        .version("0.1.0")
        .description("Java backend API for Interactive Narrative Tavern"));
  }
}
```

- [ ] **Step 2：添加 Dockerfile**

创建 `apps/server-java/Dockerfile`：

```dockerfile
FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml .
COPY src ./src
RUN mvn -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /workspace/target/interactive-narrative-tavern-server.jar /app/server.jar
EXPOSE 3000
ENTRYPOINT ["java", "-jar", "/app/server.jar"]
```

- [ ] **Step 3：忽略 Java env 文件**

修改 `.gitignore`，加入：

```gitignore
apps/server-java/.env
```

- [ ] **Step 4：在本地 env 示例中加入运行时开关**

修改 `config/local-stack.env.example`，在 `API_BASE_URL=http://127.0.0.1:3000` 后面直接加入：

```env
API_RUNTIME=nestjs
```

- [ ] **Step 5：渲染 Java env 文件**

修改 `scripts/render-stack-config.sh`，在现有 `apps/api/.env` block 后、`stack.meta.env` 前加入：

```bash
mkdir -p "$ROOT_DIR/apps/server-java"

cat > "$ROOT_DIR/apps/server-java/.env" <<EOF
SERVER_PORT=$API_PORT
SPRING_PROFILES_ACTIVE=$NODE_ENV
FRONTEND_URL=$WEB_BASE_URL
SPRING_DATASOURCE_URL=jdbc:postgresql://$POSTGRES_HOST:$POSTGRES_PORT/$POSTGRES_DB
SPRING_DATASOURCE_USERNAME=$POSTGRES_USER
SPRING_DATASOURCE_PASSWORD=$POSTGRES_PASSWORD
SPRING_DATA_REDIS_URL=redis://$REDIS_HOST:$REDIS_PORT
S3_ENDPOINT=http://$MINIO_HOST:$MINIO_PORT
S3_ACCESS_KEY=$MINIO_ROOT_USER
S3_SECRET_KEY=$MINIO_ROOT_PASSWORD
S3_BUCKET=$MINIO_BUCKET
EOF
```

修改 `stack.meta.env` block，加入：

```bash
API_RUNTIME=${API_RUNTIME:-nestjs}
```

- [ ] **Step 6：校验 shell 语法**

执行：

```bash
bash -n scripts/render-stack-config.sh
```

预期：无输出，退出码为 0。

- [ ] **Step 7：基于示例配置渲染**

执行：

```bash
bash scripts/render-stack-config.sh config/local-stack.env.example
```

预期：输出包含 `Rendered service env files from config/local-stack.env.example`。

- [ ] **Step 8：确认 Java env 文件已生成**

执行：

```bash
test -f apps/server-java/.env
```

预期：退出码为 0。

执行：

```bash
rg -n "SERVER_PORT=3000|SPRING_DATASOURCE_URL=jdbc:postgresql://127.0.0.1:5432/intavern|S3_BUCKET=interactive-narrative-tavern" apps/server-java/.env
```

预期：打印出这三个 key。

- [ ] **Step 9：提交**

```bash
git add .gitignore config/local-stack.env.example scripts/render-stack-config.sh apps/server-java/Dockerfile apps/server-java/src/main/java/com/intavern/config/OpenApiConfig.java
git commit -m "feat: wire Java backend config rendering"
```

## Task 5：给 stack-deploy 加入 Java runtime 切换

**文件：**

- 修改：`scripts/stack-deploy.sh`

**接口：**

- 消费：
  - `config/local-stack.env` 中的 `API_RUNTIME=nestjs|java`
  - Task 4 渲染出的 `apps/server-java/.env`
- 产出：
  - NestJS runtime 仍是默认值。
  - `API_RUNTIME=java` 时启动 Java runtime。

- [ ] **Step 1：先做脚本语法检查**

执行：

```bash
bash -n scripts/stack-deploy.sh
```

预期：修改前通过。

- [ ] **Step 2：加入 Java env 加载辅助变量**

修改 `scripts/stack-deploy.sh`，在 PID 文件变量声明后加入：

```bash
API_RUNTIME="${API_RUNTIME:-nestjs}"
JAVA_ENV_FILE="$ROOT_DIR/apps/server-java/.env"
JAVA_JAR="$ROOT_DIR/apps/server-java/target/interactive-narrative-tavern-server.jar"
```

- [ ] **Step 3：将 API 构建 block 改为按 runtime 分支**

替换：

```bash
npm run build:api --prefix "$ROOT_DIR" >/dev/null 2>&1 || npm run build:api --prefix "$ROOT_DIR"
```

为：

```bash
if [[ "$API_RUNTIME" == "java" ]]; then
  mvn -f "$ROOT_DIR/apps/server-java/pom.xml" -DskipTests package
else
  npm run build:api --prefix "$ROOT_DIR" >/dev/null 2>&1 || npm run build:api --prefix "$ROOT_DIR"
fi
```

- [ ] **Step 4：将 API 启动 block 改为按 runtime 分支**

替换：

```bash
nohup bash -lc "cd \"$ROOT_DIR/apps/api\" && exec node dist/main.js" >"$API_LOG" 2>&1 < /dev/null &
echo $! > "$API_PID_FILE"
disown || true
```

为：

```bash
if [[ "$API_RUNTIME" == "java" ]]; then
  if [[ -f "$JAVA_ENV_FILE" ]]; then
    set -a
    # shellcheck disable=SC1090
    source "$JAVA_ENV_FILE"
    set +a
  fi
  nohup java -jar "$JAVA_JAR" >"$API_LOG" 2>&1 < /dev/null &
else
  nohup bash -lc "cd \"$ROOT_DIR/apps/api\" && exec node dist/main.js" >"$API_LOG" 2>&1 < /dev/null &
fi
echo $! > "$API_PID_FILE"
disown || true
```

- [ ] **Step 5：打印当前选择的 runtime**

在最后 `echo "Stack deployed."` 前加入：

```bash
echo "API runtime: $API_RUNTIME"
```

- [ ] **Step 6：校验 shell 语法**

执行：

```bash
bash -n scripts/stack-deploy.sh
```

预期：无输出，退出码为 0。

- [ ] **Step 7：校验 Java 构建命令**

执行：

```bash
mvn -f apps/server-java/pom.xml -DskipTests package
```

预期：输出 `BUILD SUCCESS`，并且 `apps/server-java/target/interactive-narrative-tavern-server.jar` 存在。

- [ ] **Step 8：提交**

```bash
git add scripts/stack-deploy.sh
git commit -m "feat: support Java API runtime in stack deploy"
```

## Task 6：Phase 0 最终验证

**文件：**

- 只有当验证发现 Task 1-5 创建或修改的文件有明确问题时才修改文件。

**接口：**

- 消费：Phase 0 的所有文件。
- 产出：已验证的 Phase 0 基础骨架，可进入 Phase 1 计划。

- [ ] **Step 1：运行全部 Java 测试**

执行：

```bash
mvn -f apps/server-java/pom.xml test
```

预期：`BUILD SUCCESS`。

- [ ] **Step 2：运行 shell 语法检查**

执行：

```bash
bash -n scripts/render-stack-config.sh
```

预期：无输出，退出码为 0。

执行：

```bash
bash -n scripts/stack-deploy.sh
```

预期：无输出，退出码为 0。

- [ ] **Step 3：渲染示例配置**

执行：

```bash
bash scripts/render-stack-config.sh config/local-stack.env.example
```

预期：输出包含 `Rendered service env files from config/local-stack.env.example`。

- [ ] **Step 4：确认 git 状态只包含有意改动**

执行：

```bash
git status --short
```

预期：只有当前任务的 tracked changes。`.kiro/` 可以作为无关未跟踪输入继续存在，但不能被暂存。

- [ ] **Step 5：如果验证发现问题，提交修复**

如果 Step 1-4 需要修改文件，执行：

```bash
git add apps/server-java scripts/render-stack-config.sh scripts/stack-deploy.sh config/local-stack.env.example .gitignore
git commit -m "fix: stabilize Java foundation verification"
```

预期：提交成功。如果没有需要修复的内容，不创建空提交。

## 自审记录

规格覆盖：

- Java 21 + Spring Boot 3 + Maven 基础：Task 1。
- API 响应封装和稳定错误码：Task 2。
- traceId 传递：Task 2。
- 健康检查和就绪检查：Task 3。
- OpenAPI 配置：Task 4。
- Dockerfile：Task 4。
- 保留现有本地栈形态：Task 4-5。
- `API_RUNTIME=nestjs|java` 切流保护：Task 5。
- NestJS 保持不动：所有任务。

Phase 0 有意排除：

- MyBatis Plus mapper 不在 Phase 0 实现，因为 Java 持久化模块还没开始。
- Sa-Token 不在 Phase 0 接入，因为 Java auth endpoint 还没开始。
- LLM、配额、会话、世界模板、上传、审计和运维模块留到后续阶段计划。

红旗扫描：

- 本计划没有未解决标记、空章节或延后实现指令。

类型一致性：

- `ApiResponse`、`ErrorCode`、`BusinessException`、`TraceIdFilter`、`DependencyHealthService` 和 `HealthController` 均先定义，再被后续任务使用。

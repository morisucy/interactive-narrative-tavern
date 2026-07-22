package com.intavern.testconsole;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.security.PermissionCatalog;
import com.intavern.testconsole.TestConsoleService.TestConsoleStatus;
import com.intavern.testconsole.TestFixtureService.FixtureResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile({"local", "test"})
@ConditionalOnProperty(name = "intavern.test-console.enabled", havingValue = "true")
@RequestMapping("/api/v1/admin/test-console")
public class TestConsoleController {

  private final TestConsoleService testConsoleService;
  private final ApiResponseFactory responses;

  public TestConsoleController(TestConsoleService testConsoleService, ApiResponseFactory responses) {
    this.testConsoleService = testConsoleService;
    this.responses = responses;
  }

  @GetMapping
  @SaCheckPermission(PermissionCatalog.TEST_CONSOLE_READ)
  public ApiResponse<TestConsoleStatus> status(HttpServletRequest request) {
    return responses.ok(testConsoleService.status(), traceId(request));
  }

  @PostMapping("/scenarios/{code}")
  @SaCheckPermission(PermissionCatalog.TEST_CONSOLE_MANAGE)
  public ApiResponse<TestScenarioActivation> activate(
    @PathVariable String code,
    @Valid @RequestBody ActivateScenarioRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(
      testConsoleService.activate(parseCode(code), body.scope(), body.ttlSeconds(), body.parameters()),
      traceId(request)
    );
  }

  @PostMapping("/fixtures/{code}")
  @SaCheckPermission(PermissionCatalog.TEST_CONSOLE_MANAGE)
  public ApiResponse<FixtureResult> applyFixture(
    @PathVariable String code,
    HttpServletRequest request
  ) {
    return responses.ok(testConsoleService.applyFixture(parseFixtureCode(code)), traceId(request));
  }

  @DeleteMapping("/scenarios/{code}")
  @SaCheckPermission(PermissionCatalog.TEST_CONSOLE_MANAGE)
  public ApiResponse<Map<String, Boolean>> deactivate(
    @PathVariable String code,
    @RequestParam String scope,
    HttpServletRequest request
  ) {
    testConsoleService.deactivate(parseCode(code), scope);
    return responses.ok(Map.of("disabled", true), traceId(request));
  }

  @PutMapping("/ephemeral-provider")
  @SaCheckPermission(PermissionCatalog.TEST_CONSOLE_MANAGE)
  public ApiResponse<EphemeralModelProfile> configureProvider(
    @Valid @RequestBody ConfigureEphemeralProviderRequest body,
    HttpServletRequest request
  ) {
    return responses.ok(
      testConsoleService.configureProvider(
        body.scope(),
        body.baseUrl(),
        body.model(),
        body.apiKey(),
        body.ttlSeconds(),
        body.expectedRevisionId(),
        body.revisionId()
      ),
      traceId(request)
    );
  }

  @DeleteMapping("/ephemeral-provider")
  @SaCheckPermission(PermissionCatalog.TEST_CONSOLE_MANAGE)
  public ApiResponse<Map<String, Boolean>> disableProvider(
    @RequestParam String scope,
    @RequestParam String revisionId,
    HttpServletRequest request
  ) {
    testConsoleService.disableProvider(scope, revisionId);
    return responses.ok(Map.of("disabled", true), traceId(request));
  }

  @PostMapping("/ephemeral-provider/probe")
  @SaCheckPermission(PermissionCatalog.TEST_CONSOLE_MANAGE)
  public ApiResponse<EphemeralProviderProbe> probeProvider(
    @RequestParam String scope,
    HttpServletRequest request
  ) {
    return responses.ok(testConsoleService.probeProvider(scope), traceId(request));
  }

  private TestScenarioCode parseCode(String value) {
    try {
      return TestScenarioCode.valueOf(value.trim().toUpperCase().replace('-', '_'));
    } catch (RuntimeException exception) {
      throw new BusinessException(ErrorCode.BAD_REQUEST);
    }
  }

  private TestFixtureCode parseFixtureCode(String value) {
    try {
      return TestFixtureCode.valueOf(value.trim().toUpperCase().replace('-', '_'));
    } catch (RuntimeException exception) {
      throw new BusinessException(ErrorCode.BAD_REQUEST);
    }
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }

  public record ActivateScenarioRequest(
    @NotBlank String scope,
    @Min(1) @Max(86400) long ttlSeconds,
    Map<String, String> parameters
  ) {
    public ActivateScenarioRequest {
      parameters = parameters == null ? Map.of() : Map.copyOf(parameters);
    }
  }

  public record ConfigureEphemeralProviderRequest(
    @NotBlank String scope,
    @NotBlank String baseUrl,
    @NotBlank String model,
    @NotBlank String apiKey,
    @Min(1) @Max(86400) long ttlSeconds,
    @Pattern(regexp = "[A-Za-z0-9_-]{1,160}") String expectedRevisionId,
    @Pattern(regexp = "test-ephemeral-[A-Za-z0-9_-]{1,145}") String revisionId
  ) {
  }
}
